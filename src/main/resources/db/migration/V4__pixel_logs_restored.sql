-- true: bringing an area back wrote this row (PixelDao.bringBackPreviousPixels), nobody placed it. The
-- version before this one does not know the column; its rows get the default.
SET LOCAL lock_timeout = '10s';

ALTER TABLE pixel_logs ADD COLUMN restored boolean NOT NULL DEFAULT false;
