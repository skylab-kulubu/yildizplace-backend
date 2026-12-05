package com.weblab.rplace.weblab.rplace.entities.dtos;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** One cell of the final picture: PUT /api/finalPixels takes a list of these. */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class FinalPixelDto {

    private Integer x;

    private Integer y;

    private String color;

}
