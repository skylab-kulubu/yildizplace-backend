package com.weblab.rplace.weblab.rplace.webAPI.controllers;

import com.weblab.rplace.weblab.rplace.business.abstracts.FinalPixelService;
import com.weblab.rplace.weblab.rplace.core.utilities.results.Result;
import com.weblab.rplace.weblab.rplace.entities.dtos.FinalPixelDto;
import com.weblab.rplace.weblab.rplace.entities.dtos.FinalPixelSummaryDto;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The final picture: loaded by an admin, read by moderators and admins (SecurityConfig). */
@RestController
@RequestMapping("api/finalPixels")
@RequiredArgsConstructor
public class FinalPixelController {

    private final FinalPixelService finalPixelService;

    // The whole picture as [{"x":0,"y":0,"color":"ffffff"}, ...]; replaces the one before.
    @PutMapping
    public ResponseEntity<Result> replace(@RequestBody List<FinalPixelDto> pixels) {
        Result result = finalPixelService.replaceAll(pixels);
        return result.isSuccess() ? ResponseEntity.ok(result) : ResponseEntity.badRequest().body(result);
    }

    @GetMapping("/summary")
    public FinalPixelSummaryDto summary() {
        return finalPixelService.summary();
    }
}
