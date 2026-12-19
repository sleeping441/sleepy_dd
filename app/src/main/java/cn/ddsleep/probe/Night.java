package cn.ddsleep.probe;

import java.time.*;

final class Night {
    final long start, end;
    Night(long start, long end) {
        if (end <= start) throw new IllegalArgumentException("empty window");
        this.start = start;
        this.end = end;
    }

    static Night next(long now, ZoneId zone, String from, String to) {
        LocalTime a = LocalTime.parse(from), b = LocalTime.parse(to);
        if (a.equals(b)) throw new IllegalArgumentException("equal times");
        LocalDate day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        if (b.isBefore(a)) day = day.minusDays(1);
        for (int i = 0; i < 3; i++, day = day.plusDays(1)) {
            long start = day.atTime(a).atZone(zone).toInstant().toEpochMilli();
            LocalDate stop = b.isAfter(a) ? day : day.plusDays(1);
            long end = stop.atTime(b).atZone(zone).toInstant().toEpochMilli();
            if (end > now && end > start) return new Night(start, end);
        }
        throw new IllegalArgumentException("no upcoming window");
    }
    boolean contains(long now) { return now >= start && now < end; }
}
