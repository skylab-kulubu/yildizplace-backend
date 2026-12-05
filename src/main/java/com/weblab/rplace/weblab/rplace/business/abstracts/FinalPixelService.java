package com.weblab.rplace.weblab.rplace.business.abstracts;


import com.weblab.rplace.weblab.rplace.core.utilities.results.DataResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.Result;
import com.weblab.rplace.weblab.rplace.entities.FinalPixel;
import com.weblab.rplace.weblab.rplace.entities.dtos.FinalPixelDto;
import com.weblab.rplace.weblab.rplace.entities.dtos.FinalPixelSummaryDto;

import java.util.List;

public interface FinalPixelService {

    DataResult<FinalPixel> getFinalPixelByXAndY(int x, int y);

    // Replaces the whole final picture; an error names the first bad cell and changes nothing.
    Result replaceAll(List<FinalPixelDto> pixels);

    FinalPixelSummaryDto summary();

}
