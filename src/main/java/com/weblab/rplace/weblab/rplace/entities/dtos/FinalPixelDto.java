package com.weblab.rplace.weblab.rplace.entities.dtos;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** One cell of the final picture: PUT /api/finalPixels takes a list of these. */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class FinalPixelDto {

    private int x;

    private int y;

    private String color;

}
