package com.weblab.rplace.weblab.rplace.webAPI.controllers;

import com.weblab.rplace.weblab.rplace.business.abstracts.BanService;
import com.weblab.rplace.weblab.rplace.core.utilities.results.DataResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorCodes;
import com.weblab.rplace.weblab.rplace.core.utilities.results.Result;
import com.weblab.rplace.weblab.rplace.entities.BannedIp;
import com.weblab.rplace.weblab.rplace.entities.BannedUser;
import com.weblab.rplace.weblab.rplace.entities.ModerationAuditEntry;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("api/bans")
@RequiredArgsConstructor
public class BanController {

    private final BanService banService;


    @PostMapping("/banUser")
    public ResponseEntity<Result> banUser(@RequestParam String schoolMail, @RequestParam String reason) {
        return Answers.of(banService.banUser(schoolMail, reason));
    }

    @PostMapping("/banIp")
    public ResponseEntity<Result> banIp(@RequestParam String ip, @RequestParam String reason) {
        return Answers.of(banService.banIp(ip, reason));
    }

    // Moderators and admins (SecurityConfig: /api/bans/**); written to the audit log.
    @PostMapping("/unbanUser")
    public ResponseEntity<Result> unbanUser(@RequestParam String schoolMail, @RequestParam(required = false) String reason) {
        return Answers.of(banService.unbanUser(schoolMail, reason));
    }

    @PostMapping("/unbanIp")
    public ResponseEntity<Result> unbanIp(@RequestParam String ip, @RequestParam(required = false) String reason) {
        return Answers.of(banService.unbanIp(ip, reason));
    }

    @GetMapping("/getAuditLog")
    public DataResult<List<ModerationAuditEntry>> getAuditLog() {
        return banService.getAuditLog();
    }

    @GetMapping("/getBannedIps")
    public DataResult<List<BannedIp>> getBannedIps() {
        return banService.getBannedIps();
    }

    @GetMapping("/getBannedUsers")
    public DataResult<List<BannedUser>> getBannedUsers() {
        return banService.getBannedUsers();
    }

    // "Not banned" is this question's answer, not a failure: 200 with success false.
    @GetMapping("/isIpBanned")
    public DataResult<BannedIp> isIpBanned(@RequestParam String ip) {
        return banService.isIpBanned(ip);
    }

    @GetMapping("/isUserBanned")
    public ResponseEntity<DataResult<BannedUser>> isUserBanned(@RequestParam String schoolMail) {
        var result = banService.isUserBanned(schoolMail);
        return ErrorCodes.USER_NOT_BANNED.equals(result.getCode()) ? ResponseEntity.ok(result) : Answers.of(result);
    }



}
