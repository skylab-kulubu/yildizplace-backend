package com.weblab.rplace.weblab.rplace.business.concretes;

import com.weblab.rplace.weblab.rplace.business.abstracts.FinalPixelService;
import com.weblab.rplace.weblab.rplace.business.abstracts.PixelService;
import com.weblab.rplace.weblab.rplace.business.constants.Messages;
import com.weblab.rplace.weblab.rplace.core.utilities.results.DataResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorCodes;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorDataResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.Result;
import com.weblab.rplace.weblab.rplace.core.utilities.results.SuccessDataResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.SuccessResult;
import com.weblab.rplace.weblab.rplace.dataAccess.abstracts.FinalPixelDao;
import com.weblab.rplace.weblab.rplace.entities.FinalPixel;
import com.weblab.rplace.weblab.rplace.entities.dtos.FinalPixelDto;
import com.weblab.rplace.weblab.rplace.entities.dtos.FinalPixelSummaryDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The final picture (final_pixels). With FINAL_PIXEL_ENABLED=true a placed pixel takes the final
 * colour of its cell, so the picture appears as people play. An admin loads the picture with
 * PUT /api/finalPixels: the whole list at once, checked first, replacing the old one.
 */
@Service
public class FinalPixelManager implements FinalPixelService {

    private static final int INSERT_BATCH = 1000;

    private final FinalPixelDao finalPixelDao;

    private final PixelService pixelService;

    private final JdbcTemplate database;

    private final ModerationAudit audit;

    private final int maxX;

    private final int maxY;

    private final boolean enabled;

    public FinalPixelManager(FinalPixelDao finalPixelDao, @Lazy PixelService pixelService, JdbcTemplate database, ModerationAudit audit,
                             @Value("${canvas.max.pixel.x}") int maxX, @Value("${canvas.max.pixel.y}") int maxY,
                             @Value("${final.pixel.enabled}") boolean enabled) {
        this.finalPixelDao = finalPixelDao;
        this.pixelService = pixelService;
        this.database = database;
        this.audit = audit;
        this.maxX = maxX;
        this.maxY = maxY;
        this.enabled = enabled;
    }

    @Override
    public DataResult<FinalPixel> getFinalPixelByXAndY(int x, int y) {
        var finalPixel = finalPixelDao.findByXAndY(x, y);
        if (finalPixel.isEmpty()) {
            return ErrorDataResult.withCode(Messages.finalPixelNotFound, ErrorCodes.FINAL_PIXEL_NOT_FOUND);
        }
        return new SuccessDataResult<>(finalPixel.get(), Messages.finalPixelRetrieved);
    }

    @Override
    @Transactional
    public Result replaceAll(List<FinalPixelDto> pixels) {
        if (pixels == null || pixels.isEmpty()) {
            return new ErrorResult(Messages.finalPixelsInvalid + " Liste boş.", ErrorCodes.FINAL_PIXELS_INVALID);
        }
        long canvasCells = (long) (maxX + 1) * (maxY + 1);
        if (pixels.size() > canvasCells) {
            return new ErrorResult(Messages.finalPixelsInvalid + " Listede tuvaldekinden (" + canvasCells + ") çok hücre var.", ErrorCodes.FINAL_PIXELS_INVALID);
        }
        Set<Long> cells = new HashSet<>();
        for (int i = 0; i < pixels.size(); i++) {
            FinalPixelDto pixel = pixels.get(i);
            if (pixel == null || pixel.getX() == null || pixel.getY() == null || pixel.getX() < 0 || pixel.getX() > maxX || pixel.getY() < 0 || pixel.getY() > maxY) {
                return new ErrorResult(Messages.finalPixelsInvalid + " " + (i + 1) + ". hücrenin konumu eksik ya da tuvalin dışında.", ErrorCodes.FINAL_PIXELS_INVALID);
            }
            if (!pixelService.isAllowedColor(pixel.getColor())) {
                return new ErrorResult(Messages.finalPixelsInvalid + " " + (i + 1) + ". hücrenin rengi paletin dışında.", ErrorCodes.FINAL_PIXELS_INVALID);
            }
            if (!cells.add(((long) pixel.getX() << 32) | pixel.getY().longValue())) {
                return new ErrorResult(Messages.finalPixelsInvalid + " " + (i + 1) + ". hücre listede iki kez var.", ErrorCodes.FINAL_PIXELS_INVALID);
            }
        }

        database.update("DELETE FROM final_pixels");
        for (int from = 0; from < pixels.size(); from += INSERT_BATCH) {
            List<FinalPixelDto> batch = pixels.subList(from, Math.min(from + INSERT_BATCH, pixels.size()));
            database.batchUpdate("INSERT INTO final_pixels (x, y, color) VALUES (?, ?, ?)", batch, batch.size(),
                    (statement, pixel) -> {
                        statement.setInt(1, pixel.getX());
                        statement.setInt(2, pixel.getY());
                        statement.setString(3, pixel.getColor().toLowerCase());
                    });
        }
        audit.record("final_pixels_replaced", pixels.size() + " cells", null);
        return new SuccessResult(Messages.finalPixelsReplaced);
    }

    @Override
    public FinalPixelSummaryDto summary() {
        return new FinalPixelSummaryDto(enabled, finalPixelDao.count(), (long) (maxX + 1) * (maxY + 1));
    }
}
