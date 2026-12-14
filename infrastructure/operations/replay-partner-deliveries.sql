-- Re-queue partner deliveries that were abandoned (rejected payload or max attempts), e.g. after a
-- partner fixed its endpoint. Review the list first; the same Idempotency-Key (row id) is reused.
SELECT partner, last_error_code, last_status, count(*)
FROM partner_deliveries WHERE abandoned_at IS NOT NULL GROUP BY 1, 2, 3 ORDER BY 1, 2;

-- Example: retry everything abandoned for analytics in the last 2 days.
-- UPDATE partner_deliveries
--    SET abandoned_at = NULL, attempt_count = 0, next_attempt_at = clock_timestamp(), last_error_code = 'REPLAYED'
--  WHERE partner = 'analytics' AND abandoned_at > clock_timestamp() - interval '2 days';
