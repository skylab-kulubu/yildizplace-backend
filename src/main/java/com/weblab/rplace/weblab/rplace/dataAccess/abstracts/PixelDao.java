package com.weblab.rplace.weblab.rplace.dataAccess.abstracts;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import com.weblab.rplace.weblab.rplace.entities.Pixel;
import com.weblab.rplace.weblab.rplace.entities.dtos.PixelDto;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;

@Repository
public interface PixelDao extends JpaRepository<Pixel, Integer> {

	Pixel findByXAndY(int x, int y);

	List<Pixel> findAllByOrderByXAscYAsc();

	@Transactional
	@Modifying
	@Query("UPDATE Pixel p SET p.color = :newColor WHERE p.x >= :startX AND p.x <= :endX AND p.y >= :startY AND p.y <= :endY")
	void updateColors(String newColor, int startX, int endX, int startY, int endY);

	/** A cell that was brought back, with the colour it has now. */
	interface RestoredCell {

		int getX();

		int getY();

		String getColor();
	}

	// Undoes the last placement on every cell of the area: the cell gets the colour it had before it, white
	// if there was none. Rows written here (restored) are not placements, so asking twice undoes one
	// placement, and a colour undone once is not what a later undo brings back. Cells nobody placed a
	// pixel on stay as they are, and so do cells placed on after askedAt: an area is brought back in parts,
	// and a pixel placed before its part's turn would be undone in place of the one meant. Returns the
	// cells that changed, column by column.
	@Transactional
	@Query(nativeQuery = true, value = """
			WITH target AS (
			    SELECT p.id, coalesce(earlier.new_color, 'ffffff') AS color
			    FROM pixels p
			    CROSS JOIN LATERAL (
			        SELECT l.placed_at, l.id FROM pixel_logs l
			        WHERE l.pixel_id = p.id AND NOT l.restored AND l.placed_at IS NOT NULL
			        ORDER BY l.placed_at DESC, l.id DESC LIMIT 1) latest
			    LEFT JOIN LATERAL (
			        SELECT l.new_color FROM pixel_logs l
			        WHERE l.pixel_id = p.id AND (l.placed_at, l.id) < (latest.placed_at, latest.id)
			        ORDER BY l.placed_at DESC, l.id DESC LIMIT 1) earlier ON true
			    WHERE p.x BETWEEN :startX AND :endX AND p.y BETWEEN :startY AND :endY AND latest.placed_at <= :askedAt
			), changed AS (
			    UPDATE pixels p SET color = target.color FROM target
			    WHERE p.id = target.id AND p.color IS DISTINCT FROM target.color
			    RETURNING p.id, p.x, p.y, p.color
			), logged AS (
			    INSERT INTO pixel_logs (new_color, placed_at, placer_ip, pixel_id, user_id, restored)
			    SELECT color, CURRENT_TIMESTAMP, :placerIp, id, :userId, true FROM changed
			)
			SELECT x, y, color FROM changed ORDER BY x, y""")
	List<RestoredCell> bringBackPreviousPixels(int startX, int endX, int startY, int endY, Date askedAt, int userId, String placerIp);

	// Cells placed on or brought back in the range, each once, with the colour they have now.
	@Query("SELECT new com.weblab.rplace.weblab.rplace.entities.dtos.PixelDto(p.x, p.y, p.color) FROM Pixel p "
			+ "WHERE p.id IN (SELECT l.pixel.id FROM PixelLog l WHERE l.placedAt BETWEEN :startDate AND :endDate)")
	List<PixelDto> findChangedBetween(Date startDate, Date endDate);

	@Query("SELECT new com.weblab.rplace.weblab.rplace.entities.dtos.PixelDto(p.x, p.y, p.color) FROM Pixel p")
	List<PixelDto> findAllCells();

	List<Pixel> findAllByXBetweenAndYBetween(int startX, int endX, int startY, int endY);


}
