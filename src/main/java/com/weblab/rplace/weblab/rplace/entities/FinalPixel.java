package com.weblab.rplace.weblab.rplace.entities;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Entity
@AllArgsConstructor
@NoArgsConstructor
@Builder
// One colour per cell; the index also serves the lookup every placed pixel makes in final mode.
@Table(name="final_pixels", uniqueConstraints = @UniqueConstraint(name = "final_pixels_x_y_key", columnNames = {"x", "y"}))
public class FinalPixel {


    @Id
    @Column(name = "id")
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int id;

    @Column(name="x")
    private int x;

    @Column(name="y")
    private int y;

    @Column(name="color")
    private String color;
}
