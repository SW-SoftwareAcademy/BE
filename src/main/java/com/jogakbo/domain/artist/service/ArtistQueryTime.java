package com.jogakbo.domain.artist.service;

import org.springframework.stereotype.Component;
import java.time.Clock;
import java.time.ZonedDateTime;

@Component
public class ArtistQueryTime {
    private final Clock clock;
    public ArtistQueryTime() { this(Clock.systemDefaultZone()); }
    ArtistQueryTime(Clock clock) { this.clock = clock; }
    public ZonedDateTime now() { return ZonedDateTime.now(clock); }
}
