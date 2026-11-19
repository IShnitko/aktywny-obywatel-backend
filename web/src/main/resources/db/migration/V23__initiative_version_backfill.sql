-- Поправка данных (S7 QA): строки, вставленные демонстрационным SQL,
-- не заполняли колонку @Version — Hibernate при первом update() делал NULL+1
-- и падал NullPointerException (планировщик напоминаний WF-70 и закрытие
-- консультаций WF-37 не могли отметить изменение). Начальная версия = 0
-- для всех таблиц с оптимистичной блокировкой (WNF-22).
UPDATE community_initiative  SET version = 0 WHERE version IS NULL;
UPDATE community_consultation SET version = 0 WHERE version IS NULL;
