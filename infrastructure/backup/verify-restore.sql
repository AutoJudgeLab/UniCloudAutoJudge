-- Run after a restore. Every accepted submission must have its source key and, when completed, a result.
SELECT status, count(*) FROM submissions GROUP BY status ORDER BY status;
SELECT count(*) AS completed_without_result
FROM submissions s LEFT JOIN submission_results r ON r.submission_id = s.id
WHERE s.status = 'COMPLETED' AND r.id IS NULL;                      -- expected 0
SELECT count(*) AS unpublished_outbox FROM outbox_events WHERE published_at IS NULL;
SELECT max(submitted_at) AS newest_submission, max(completed_at) AS newest_result FROM submissions;
