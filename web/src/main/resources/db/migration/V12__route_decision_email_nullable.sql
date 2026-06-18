-- department_email może być puste: wydział może mieć tylko apiUrl,
-- albo mail jeszcze nieuzupełniony (maile wydziałów są opcjonalne).
ALTER TABLE route_decisions ALTER COLUMN department_email DROP NOT NULL;
