package com.weblab.rplace.weblab.rplace.webAPI.controllers;

import com.weblab.rplace.weblab.rplace.business.abstracts.UserTokenService;
import com.weblab.rplace.weblab.rplace.core.utilities.results.DataResult;
import com.weblab.rplace.weblab.rplace.entities.UserToken;
import com.weblab.rplace.weblab.rplace.entities.dtos.TokenExtendRequestDto;
import com.weblab.rplace.weblab.rplace.entities.dtos.TokenExtendResponseDto;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("api/userTokens")
@RequiredArgsConstructor
public class UserTokenController {

    private final UserTokenService userTokenService;


    @GetMapping("/getUserToken")
    public ResponseEntity<DataResult<UserToken>> getUserToken(String userToken){
        return Answers.of(userTokenService.getUserToken(userToken));
    }


    @PostMapping("/extendToken")
    public ResponseEntity<DataResult<TokenExtendResponseDto>> extendToken(@RequestBody TokenExtendRequestDto tokenExtendRequestDto){
        return Answers.of(userTokenService.extendToken(tokenExtendRequestDto));
    }

    @GetMapping("/getAll")
    public DataResult<List<UserToken>> getAll(){
        return userTokenService.getAll();
    }
}
