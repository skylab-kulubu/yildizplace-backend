package com.weblab.rplace.weblab.rplace.dataAccess.abstracts;

import com.weblab.rplace.weblab.rplace.entities.PixelLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

@Repository
public interface PixelLogDao extends JpaRepository<PixelLog, Integer> {

    List<PixelLog> findAllByPixelIdOrderByPlacedAtDesc(int pixelId);

    List<PixelLog> findAllByPlacerIpOrderByPlacedAtDesc(String placerIp);

    List<PixelLog> findAllByPlacedAtBetweenOrderByPlacedAt(Date startDate, Date endDate);

    List<PixelLog> findAllByUserSchoolMail(String schoolMail);



}
