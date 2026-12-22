package com.weblab.rplace.weblab.rplace.dataAccess.abstracts;

import com.weblab.rplace.weblab.rplace.entities.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;

@Repository
public interface UserDao extends JpaRepository<User, Integer> {

    // In any letter case: accounts from before addresses were put in lowercase may still have capitals.
    @Query("SELECT u FROM User u WHERE lower(u.schoolMail) = lower(:schoolMail)")
    User findBySchoolMail(@Param("schoolMail") String schoolMail);

    /** Opens the account with ROLE_USER, unless the address has one or gets one at this very moment. */
    @Transactional
    @Modifying
    @Query(nativeQuery = true, value = """
            WITH created AS (
                INSERT INTO users (school_mail) VALUES (:schoolMail)
                ON CONFLICT (lower(school_mail)) DO NOTHING RETURNING id)
            INSERT INTO authorities (user_id, role) SELECT id, 'ROLE_USER' FROM created""")
    void createIfAbsent(@Param("schoolMail") String schoolMail);

    User findById(int id);

    // Starts the wait between two pixels in one statement and returns 1 if this pixel may be placed: of
    // requests that arrive at the same moment, whichever instance they reach, only one gets 1. With
    // withoutWaiting = true (elevated sessions) only the time is written.
    @Transactional
    @Modifying
    @Query("UPDATE User u SET u.lastPlacedAt = :now WHERE u.id = :userId AND (:withoutWaiting = true OR u.lastPlacedAt IS NULL OR u.lastPlacedAt < :lastPlacedBefore)")
    int claimPlacement(int userId, Date now, Date lastPlacedBefore, boolean withoutWaiting);
}
