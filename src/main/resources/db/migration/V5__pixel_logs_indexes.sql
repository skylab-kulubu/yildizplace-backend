-- Built without stopping writes: people go on placing pixels on the version that still runs. Outside a
-- transaction (V5__pixel_logs_indexes.sql.conf), so a start that is cut off can leave a half-built,
-- invalid index behind; the next start drops it and builds it again.

-- The last placements on one cell (PixelDao.bringBackPreviousPixels, a cell's history).
DROP INDEX CONCURRENTLY IF EXISTS pixel_logs_pixel_id_placed_at_idx;
CREATE INDEX CONCURRENTLY pixel_logs_pixel_id_placed_at_idx ON pixel_logs (pixel_id, placed_at DESC, id DESC);

-- What was placed in a time range (PixelDao.findChangedBetween).
DROP INDEX CONCURRENTLY IF EXISTS pixel_logs_placed_at_idx;
CREATE INDEX CONCURRENTLY pixel_logs_placed_at_idx ON pixel_logs (placed_at);
