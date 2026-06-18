-- source bywa dłuższe niż 50 znaków, np. "DEPARTMENT:Zarząd Dróg i Utrzymania Miasta we Wrocławiu"
ALTER TABLE complaint_status_history ALTER COLUMN source TYPE VARCHAR(255);
