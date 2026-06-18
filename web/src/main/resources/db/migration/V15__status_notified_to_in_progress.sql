-- Zmiana modelu statusów: NOTIFIED -> IN_PROGRESS (W realizacji)
UPDATE complaints SET status = 'IN_PROGRESS' WHERE status = 'NOTIFIED';
UPDATE complaint_status_history SET new_status = 'IN_PROGRESS' WHERE new_status = 'NOTIFIED';
UPDATE complaint_status_history SET old_status = 'IN_PROGRESS' WHERE old_status = 'NOTIFIED';
