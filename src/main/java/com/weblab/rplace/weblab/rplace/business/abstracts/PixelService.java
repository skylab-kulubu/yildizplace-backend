package com.weblab.rplace.weblab.rplace.business.abstracts;

import java.util.List;
import java.util.function.Consumer;

import com.weblab.rplace.weblab.rplace.core.utilities.results.DataResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.Result;
import com.weblab.rplace.weblab.rplace.entities.Pixel;
import com.weblab.rplace.weblab.rplace.entities.dtos.FillDto;
import com.weblab.rplace.weblab.rplace.entities.dtos.PixelDto;
import com.weblab.rplace.weblab.rplace.entities.dtos.ProtectedPixelRequestDto;

public interface PixelService  {


	DataResult<List<Pixel>> getBoard();

	DataResult<List<String>> getColors();

	DataResult<Pixel> addPixel(Pixel pixel, String  ipAddress);

	DataResult<Pixel> getByXAndY(int x, int y);

	DataResult<List<PixelDto>> getPixelsBetweenDates(long unixStartDate, long unixEndDate);

	DataResult<FillDto> fill(FillDto fillDto, String ipAddress);

	// In parts, each in a short transaction of its own; onRestored gets what a part changed, as
	// one-coloured areas, once it is written. Safe to ask for again if it breaks off.
	DataResult<FillDto> bringBackPreviousPixels(FillDto fillDto, String ipAddress, Consumer<FillDto> onRestored);

	DataResult<Pixel> addProtectedPixel(ProtectedPixelRequestDto protectedPixelRequestDto, String ipAddress);

	// One of the palette's colours, in any of the spellings the canvas accepts.
	boolean isAllowedColor(String color);
}

