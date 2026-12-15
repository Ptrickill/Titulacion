-- MEJ-20 (RHE-107): when the person last reviewed its own personal data (patient in the portal, staff member in its
-- area). Null until the first review: the first login after this migration offers the review to every account once.
-- No data changes.

ALTER TABLE patients ADD COLUMN personal_data_reviewed_at timestamptz;

ALTER TABLE staff_records ADD COLUMN personal_data_reviewed_at timestamptz;
