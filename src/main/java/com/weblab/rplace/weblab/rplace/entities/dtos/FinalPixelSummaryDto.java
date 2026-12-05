package com.weblab.rplace.weblab.rplace.entities.dtos;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * GET /api/finalPixels/summary: whether the final-picture mode is on (FINAL_PIXEL_ENABLED), how many
 * cells the picture has, and how many the canvas has. In that mode a cell without a final colour
 * cannot be placed.
 */
@Getter
@AllArgsConstructor
public class FinalPixelSummaryDto {

    private boolean enabled;

    private long count;

    private long canvasCells;

}
