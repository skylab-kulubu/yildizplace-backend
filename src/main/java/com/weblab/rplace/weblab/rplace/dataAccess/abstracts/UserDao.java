package com.weblab.rplace.weblab.rplace.dataAccess.abstracts;

import com.weblab.rplace.weblab.rplace.entities.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;

@Repository
public interface UserDao extends JpaRepository<User, Integer> {

    User findBySchoolMail(String schoolMail);

    User findById(int id);

    // Starts the wait between two pixels in one statement and returns 1 if this pixel may be placed: of
    // requests that arrive at the same moment, whichever instance they reach, only one gets 1. With
    // withoutWaiting = true (elevated sessions) only the time is written.
    @Transactional
    @Modifying
    @Query("UPDATE User u SET u.lastPlacedAt = :now WHERE u.id = :userId AND (:withoutWaiting = true OR u.lastPlacedAt IS NULL OR u.lastPlacedAt < :lastPlacedBefore)")
    int claimPlacement(int userId, Date now, Date lastPlacedBefore, boolean withoutWaiting);
}
