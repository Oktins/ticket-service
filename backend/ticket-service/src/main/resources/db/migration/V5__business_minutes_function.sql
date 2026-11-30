-- Считает целые минуты пересечения интервала с рабочими окнами в Europe/Minsk.
-- Неописанные в календаре дни считаются полными рабочими днями с понедельника по пятницу.
CREATE FUNCTION business_minutes_between(a timestamptz, b timestamptz)
RETURNS integer LANGUAGE sql STABLE AS $$
SELECT CASE WHEN a IS NULL OR b IS NULL OR a >= b THEN 0 ELSE (
    SELECT COALESCE(SUM(GREATEST(0, FLOOR(EXTRACT(EPOCH FROM (
        LEAST(b, ((day.d::date + CASE WHEN calendar.day_type = 'SHORTENED'
                     THEN time '17:00' ELSE time '18:00' END) AT TIME ZONE 'Europe/Minsk'))
        - GREATEST(a, ((day.d::date + time '09:00') AT TIME ZONE 'Europe/Minsk'))
    )) / 60))), 0)::integer
    FROM generate_series((a AT TIME ZONE 'Europe/Minsk')::date::timestamp,
                         (b AT TIME ZONE 'Europe/Minsk')::date::timestamp, interval '1 day') AS day(d)
    LEFT JOIN business_calendar calendar ON calendar.calendar_date = day.d::date
    WHERE COALESCE(calendar.day_type,
        CASE WHEN EXTRACT(ISODOW FROM day.d) <= 5 THEN 'WORKING' ELSE 'NON_WORKING' END) <> 'NON_WORKING'
) END;
$$;
