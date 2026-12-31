package com.weblab.rplace.weblab.rplace.business.concretes;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

import com.weblab.rplace.weblab.rplace.business.abstracts.*;
import com.weblab.rplace.weblab.rplace.business.constants.Messages;
import com.weblab.rplace.weblab.rplace.core.utilities.results.*;
import com.weblab.rplace.weblab.rplace.entities.Role;
import com.weblab.rplace.weblab.rplace.entities.UserToken;
import com.weblab.rplace.weblab.rplace.entities.dtos.FillDto;
import com.weblab.rplace.weblab.rplace.entities.dtos.PixelDto;
import com.weblab.rplace.weblab.rplace.entities.dtos.ProtectedPixelRequestDto;
import lombok.AllArgsConstructor;
import lombok.Data;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import com.weblab.rplace.weblab.rplace.dataAccess.abstracts.PixelDao;
import com.weblab.rplace.weblab.rplace.entities.Pixel;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PixelManager implements PixelService {

	private static final Logger log = LoggerFactory.getLogger(PixelManager.class);

	// A longer range of getPixelsBetweenDates is answered with the whole canvas.
	private static final Duration LONGEST_LOG_RANGE = Duration.ofHours(24);

	// Cells one transaction of bringBackPreviousPixels locks, at most (one column at least).
	private static final int CELLS_BROUGHT_BACK_AT_ONCE = 1000;

	// Between two parts that changed something: every open canvas gets up to a message a cell.
	private static final Duration PAUSE_BETWEEN_PARTS = Duration.ofMillis(100);

	private final PixelDao pixelDao;

	private final PixelLogService pixelLogService;

	private final UserService userService;

	private final BanService banService;

	private final FinalPixelService finalPixelService;

	private final ModerationAudit audit;
	private final UserTokenService userTokenService;

	@Value("${canvas.max.pixel.x}")
	private String canvasMaxPixelX;

	@Value("${canvas.max.pixel.y}")
	private String canvasMaxPixelY;

	@Value("${school.mail.enabled}")
	private Boolean isSchoolMailEnabled;

	@Value("${final.pixel.enabled}")
	private Boolean isFinalPixelEnabled;

	public PixelManager(BanService banService, PixelDao pixelDao, @Lazy PixelLogService pixelLogService, UserService userService, FinalPixelService finalPixelService, UserTokenService userTokenService, ModerationAudit audit) {
		this.banService = banService;
		this.pixelDao = pixelDao;
		this.pixelLogService = pixelLogService;
		this.userService = userService;
		this.finalPixelService = finalPixelService;
		this.userTokenService = userTokenService;
		this.audit = audit;
	}

	@Override
	public DataResult<List<Pixel>> getBoard() {
		var result =pixelDao.findAllByOrderByXAscYAsc();

		return new SuccessDataResult<List<Pixel>>(result, Messages.boardSuccessfullyBrought);
	}


	@Override
	public DataResult<List<String>> getColors() {

		var result = pixelDao.findAllByOrderByXAscYAsc();

		if (result == null) {
			return new ErrorDataResult<>(Messages.getPixelsUnsuccessful);
		}

		List<String> colors = result.stream().map(p -> p.getColor()).toList();

		return new SuccessDataResult<List<String>>(colors, Messages.colorsMatrisSuccessfullyBrought);
	}

	private boolean CheckIfPixelExistsByList(List<Pixel> result, int x, int y) {
		for(Pixel pixel : result){
			if(pixel.getX() == x && pixel.getY() == y){
				return true;
			}
		}
		return false;
	}



	@Override
	public DataResult<Pixel> addPixel(Pixel pixel, String ipAddress) {
		var loggedInUserResult = userService.getAuthenticatedUser();

		if (!loggedInUserResult.isSuccess()) {
			return ErrorDataResult.withCode(loggedInUserResult.getMessage(), loggedInUserResult.getCode());
		}

		var loggedInUser = loggedInUserResult.getData();

		var userResult = userService.getUserBySchoolMail(loggedInUser.getSchoolMail());
		if (!userResult.isSuccess()) {
			return ErrorDataResult.withCode(userResult.getMessage(), userResult.getCode());
		}

		if(isSchoolMailEnabled && !CheckIfSchoolMailCorrect(userResult.getData().getSchoolMail())){
			return ErrorDataResult.withCode(Messages.invalidSchoolMailToAddPixel, ErrorCodes.SCHOOL_MAIL_REQUIRED);
		}


		// An address ban is TokenAuthFilter's: it does not hold for admins and moderators.
		var userBanResult = banService.isUserBanned(userResult.getData().getSchoolMail());
		if(userBanResult.isSuccess()){
			return ErrorDataResult.withCode(userBanResult.getMessage(), ErrorCodes.BANNED);
		}

		var userTokenResult = userTokenService.getAuthenticatedUsersToken();
		if (!userTokenResult.isSuccess()) {
			return ErrorDataResult.withCode(userTokenResult.getMessage(), userTokenResult.getCode());
		}
		var userToken = userTokenResult.getData();
		LocalDateTime validUntil = userToken.getValidUntil();
		if (validUntil == null || validUntil.isBefore(LocalDateTime.now())) {
			return ErrorDataResult.withCode(Messages.tokenExpired, ErrorCodes.TURNSTILE_EXPIRED);
		}

		if (isFinalPixelEnabled) {
			var finalPixelResult = finalPixelService.getFinalPixelByXAndY(pixel.getX(), pixel.getY());

			if (!finalPixelResult.isSuccess()) {
				return ErrorDataResult.withCode(finalPixelResult.getMessage(), finalPixelResult.getCode());
			}

			if (!mayPlaceNow(userResult.getData().getId(), userToken)) {
				return ErrorDataResult.withCode(Messages.lastPlacedTimeMustBeCorrect, ErrorCodes.PIXEL_COOLDOWN);
			}

			// A cell nobody has painted yet has no row: it gets one, in the final colour.
			var pixelToChange = pixelDao.findByXAndY(pixel.getX(), pixel.getY());
			if (pixelToChange == null) {
				pixelToChange = Pixel.builder().x(pixel.getX()).y(pixel.getY()).build();
			}

			pixelToChange.setColor(finalPixelResult.getData().getColor());

			pixelDao.save(pixelToChange);
			pixelLogService.addPixelLog(pixelToChange, pixelToChange.getColor(), ipAddress);

			return new SuccessDataResult<>(pixelToChange, Messages.pixelColorChanged);
		}


		//pixel rengi doğru mu?
		if(!CheckIfColorsCorrect(pixel)){
			return ErrorDataResult.withCode(Messages.colorMustBeCorrect, ErrorCodes.COLOR_INVALID);
		}

		if(!CheckIfPixelInsideCanvas(pixel)){
			return ErrorDataResult.withCode(Messages.pixelMustBeInsideCanvas, ErrorCodes.PIXEL_OUTSIDE_CANVAS);
		}

		// Last, so that a refused pixel does not start the wait.
		if (!mayPlaceNow(userResult.getData().getId(), userToken)) {
			return ErrorDataResult.withCode(Messages.lastPlacedTimeMustBeCorrect, ErrorCodes.PIXEL_COOLDOWN);
		}

		if(CheckIfPixelExists(pixel) == true) {
			var pixelToChange = pixelDao.findByXAndY(pixel.getX(), pixel.getY());
			String oldColor = pixelToChange.getColor();

			pixelToChange.setColor(pixel.getColor());
			pixelDao.save(pixelToChange);
			pixelLogService.addPixelLog(pixelToChange, oldColor, ipAddress);

			return new SuccessDataResult<>(pixel, Messages.pixelColorChanged);
		}

		pixelDao.save(pixel);
		pixelLogService.addPixelLog(pixel,pixel.getColor(), ipAddress);
		return new SuccessDataResult<>(pixel,Messages.pixelSuccessfullyAddedToDatabase);
	}

	private boolean CheckIfSchoolMailCorrect(String schoolMail) {
		return schoolMail.endsWith("@std.yildiz.edu.tr");
	}

	private boolean CheckIfPixelInsideCanvas(Pixel pixel) {

		if (pixel.getX() < 0 || pixel.getX() > Integer.parseInt(canvasMaxPixelX) || pixel.getY() < 0 || pixel.getY() > Integer.parseInt(canvasMaxPixelY)) {
			return false;
		}
		return true;

	}

	// Admins and moderators do not wait between pixels: by the session's role, not the authorities table (ADR 0060).
	private boolean mayPlaceNow(int userId, UserToken session) {
		boolean withoutWaiting = session.grantedRoles().contains(Role.ROLE_MODERATOR) || session.grantedRoles().contains(Role.ROLE_ADMIN);
		return userService.claimPlacement(userId, withoutWaiting);
	}

	// The area of a fill in the audit log: x1,y1-x2,y2.
	private static String area(FillDto fillDto) {
		return fillDto.getStartX() + "," + fillDto.getStartY() + "-" + fillDto.getEndX() + "," + fillDto.getEndY();
	}

	@Override
	public boolean isAllowedColor(String color) {
		return CheckIfColorsCorrect(Pixel.builder().color(color).build());
	}

	private boolean CheckIfColorsCorrect(Pixel pixel){

		if (pixel.getColor() == null) {
			return false;
		}

		List<String> colorsToCheck = Arrays.asList(
				"0x6d001a", "6d001a",
				"0xbe0039", "be0039",
				"0xff4500", "ff4500",
				"0xffa800", "ffa800",
				"0xffd635", "ffd635",
				"0xfff8b8", "fff8b8",
				"0x00a368", "00a368","a368",
				"0x00cc78", "00cc78","cc78",
				"0x7eed56", "7eed56",
				"0x00756f", "00756f","756f",
				"0x009eaa", "009eaa","9eaa",
				"0x00ccc0", "00ccc0","ccc0",
				"0x2450a4", "2450a4",
				"0x3690ea", "3690ea",
				"0x51e9f4", "51e9f4",
				"0x493ac1", "493ac1",
				"0x6a5cff", "6a5cff",
				"0x94b3ff", "94b3ff",
				"0x811e9f", "811e9f",
				"0xb44ac0", "b44ac0",
				"0xe4abff", "e4abff",
				"0xde107f", "de107f",
				"0xff3881", "ff3881",
				"0xff99aa", "ff99aa",
				"0x6d482f", "6d482f",
				"0x9c6926", "9c6926",
				"0xffb470", "ffb470",
				"0x000000", "0",
				"0x515252", "515252",
				"0x898d90", "898d90",
				"0xd4d7d9", "d4d7d9",
				"0xffffff", "ffffff");

		String color = pixel.getColor().toLowerCase();

		return colorsToCheck.contains(color);
	}

	private boolean CheckIfPixelExists(Pixel pixel) {

		var result = pixelDao.findByXAndY(pixel.getX(), pixel.getY());

		if(result == null) {
			return false;
		}
		return true;
	}


	@Override
	public DataResult<Pixel> getByXAndY(int x, int y) {

		return new SuccessDataResult<Pixel>(pixelDao.findByXAndY(x, y),Messages.pixelSuccessfullyBrought);

	}

	@Override
	public DataResult<List<PixelDto>> getPixelsBetweenDates(long unixStartDate, long unixEndDate) {
		// Far-off times are all the same to the log, and do not fit a date.
		long latest = System.currentTimeMillis() / 1000 + 60;
		long start = Math.clamp(unixStartDate, 0L, latest);
		long end = Math.clamp(unixEndDate, 0L, latest);
		Date startDate = new Date(start * 1000);
		Date endDate = new Date(end * 1000);

		// After a long absence the whole canvas says the same as the log, without reading it.
		List<PixelDto> cells = end - start > LONGEST_LOG_RANGE.toSeconds()
				? pixelDao.findAllCells()
				: pixelDao.findChangedBetween(startDate, endDate);

		if (cells.isEmpty()) {
			return ErrorDataResult.withCode(Messages.getPixelsUnsuccessful, ErrorCodes.NO_PIXELS_FOUND);
		}

		return new SuccessDataResult<List<PixelDto>>(cells, Messages.pixelSuccessfullyBrought + " Başlangıç: " + startDate + " Bitiş: " + endDate);

	}


	@Transactional
	@Override
	public DataResult<FillDto> fill(FillDto fillDto, String ipAddress) {

		if(!CheckIfColorsCorrect(Pixel.builder().color(fillDto.getColor()).build())){
			return ErrorDataResult.withCode(Messages.colorMustBeCorrect, ErrorCodes.COLOR_INVALID);
		}

		if (fillDto.getStartX() > fillDto.getEndX() || fillDto.getStartY() > fillDto.getEndY()) {
			return ErrorDataResult.withCode(Messages.fillAreaMustBeCorrect, ErrorCodes.FILL_AREA_INVALID);
		}

		pixelDao.updateColors(fillDto.getColor(), fillDto.getStartX(), fillDto.getEndX(), fillDto.getStartY(), fillDto.getEndY());
		pixelLogService.addPixelLogsWithQuery(fillDto.getStartX(), fillDto.getEndX(), fillDto.getStartY(), fillDto.getEndY(), ipAddress);
		audit.record("canvas_fill", area(fillDto) + " " + fillDto.getColor().toLowerCase(), null);

		return new SuccessDataResult<>(fillDto, Messages.fillSuccessfullyExecuted);

	}

	@Override
	public DataResult<FillDto> bringBackPreviousPixels(FillDto fillDto, String ipAddress, Consumer<FillDto> onRestored) {

		if (fillDto.getStartX() > fillDto.getEndX() || fillDto.getStartY() > fillDto.getEndY()) {
			return ErrorDataResult.withCode(Messages.fillAreaMustBeCorrect, ErrorCodes.FILL_AREA_INVALID);
		}

		var adminResult = userService.getAuthenticatedUser();
		if (!adminResult.isSuccess()) {
			return ErrorDataResult.withCode(adminResult.getMessage(), adminResult.getCode());
		}
		int adminId = adminResult.getData().getId();

		Date askedAt = new Date();

		// Before the first part: what is done stays done if a later part fails.
		audit.record("canvas_bring_back", area(fillDto), null);

		int startX = Math.max(fillDto.getStartX(), 0);
		int endX = Math.min(fillDto.getEndX(), Integer.parseInt(canvasMaxPixelX));
		int startY = Math.max(fillDto.getStartY(), 0);
		int endY = Math.min(fillDto.getEndY(), Integer.parseInt(canvasMaxPixelY));
		int columns = Math.max(1, CELLS_BROUGHT_BACK_AT_ONCE / Math.max(1, endY - startY + 1));
		for (int x = startX; x <= endX; x += columns) {
			var restored = pixelDao.bringBackPreviousPixels(x, Math.min(x + columns - 1, endX), startY, endY, askedAt, adminId, ipAddress);
			areasOfOneColour(restored).forEach(onRestored);
			if (!restored.isEmpty() && x + columns <= endX) {
				LockSupport.parkNanos(PAUSE_BETWEEN_PARTS.toNanos());
			}
		}

		return new SuccessDataResult<>(null,Messages.bringBackPreviousPixelsSuccessfullyExecuted);


	}

	// The cells (column by column) as few areas of one colour, the only thing /topic/fill can say: runs down
	// a column first, then the same run in the next column joins it.
	private static List<FillDto> areasOfOneColour(List<PixelDao.RestoredCell> cells) {
		List<FillDto> runs = new ArrayList<>();
		for (var cell : cells) {
			FillDto last = runs.isEmpty() ? null : runs.getLast();
			if (last != null && last.getStartX() == cell.getX() && last.getEndY() == cell.getY() - 1 && last.getColor().equals(cell.getColor())) {
				last.setEndY(cell.getY());
			} else {
				runs.add(new FillDto(cell.getX(), cell.getY(), cell.getX(), cell.getY(), cell.getColor(), null));
			}
		}

		List<FillDto> areas = new ArrayList<>();
		Map<String, FillDto> latestByRows = new HashMap<>();
		for (FillDto run : runs) {
			String rows = run.getStartY() + "-" + run.getEndY() + " " + run.getColor();
			FillDto left = latestByRows.get(rows);
			if (left != null && left.getEndX() == run.getStartX() - 1) {
				left.setEndX(run.getStartX());
			} else {
				latestByRows.put(rows, run);
				areas.add(run);
			}
		}
		return areas;
	}

	@Override
	public DataResult<Pixel> addProtectedPixel(ProtectedPixelRequestDto protectedPixelRequestDto, String ipAddress) {

		var userTokenResult = userTokenService.getAuthenticatedUsersToken();
		if (!userTokenResult.isSuccess()) {
			return ErrorDataResult.withCode(userTokenResult.getMessage(), userTokenResult.getCode());
		}
		var userToken = userTokenResult.getData();

		String incomingToken = protectedPixelRequestDto.getToken();
		String savedToken = userToken.getCloudflareToken();

		if (savedToken == null || !savedToken.equals(incomingToken)) {
			return ErrorDataResult.withCode(Messages.tokenInvalidOrNotMatched, ErrorCodes.TURNSTILE_MISMATCH);
		}

		if (userToken.getValidUntil() == null || userToken.getValidUntil().isBefore(LocalDateTime.now())) {
			return ErrorDataResult.withCode(Messages.tokenExpired, ErrorCodes.TURNSTILE_EXPIRED);
		}


		DecryptedResult decrypted = decryptedCoord(protectedPixelRequestDto.getNumber());
		if (!decrypted.isValid()){

			log.debug("addProtectedPixel: the number did not decrypt to a cell");

			return ErrorDataResult.withCode(Messages.invalidOrExpiredRequest, ErrorCodes.PIXEL_REQUEST_INVALID);
		}

		Pixel pixelToSend = Pixel.builder()
				.x(decrypted.getX())
				.y(decrypted.getY())
				.color(protectedPixelRequestDto.getColor())
				.build();


		return this.addPixel(pixelToSend, ipAddress);

	}


	private DecryptedResult decryptedCoord(long encryptedValLong) {
		int encryptedVal = (int) encryptedValLong;

		final int TIME_STEP = 10;
		final int SECRET_SALT = 68524471;
		final int MIXING_PRIME = (int) 2654435761L;

		long currentUnixTime = System.currentTimeMillis() / 1000L;
		int currentWindow = (int) (currentUnixTime / TIME_STEP);

		int[] possibleWindows = {currentWindow, currentWindow - 1, currentWindow + 1};

		int maxX = Integer.parseInt(canvasMaxPixelX);
		int maxY = Integer.parseInt(canvasMaxPixelY);

		for (int window : possibleWindows) {
			int timeKey = window * MIXING_PRIME;

			int unpacked = encryptedVal ^ SECRET_SALT ^ timeKey;

			int magicCheck = (unpacked >>> 24) & 0xFF;

			if (magicCheck == 0xA5) {
				int x = (unpacked >>> 12) & 0xFFF;
				int y = unpacked & 0xFFF;

				if (x >= 0 && x <= maxX && y >= 0 && y <= maxY) {
					return new DecryptedResult(x, y, true);
				} else {
					log.debug("addProtectedPixel: the number decrypted to a cell outside the canvas");
					return new DecryptedResult(0, 0, false);
				}
			}
		}

		log.debug("addProtectedPixel: the number did not decrypt (clock drift or a forged number)");
		return new DecryptedResult(0, 0, false);
	}


	@Data
	@AllArgsConstructor
	private static class DecryptedResult {
		private int x;
		private int y;
		private boolean valid;
	}


}