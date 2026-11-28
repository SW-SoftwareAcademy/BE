package com.jogakbo.domain.translation.entity;
import jakarta.persistence.*;
import java.time.LocalDate;
@Entity @Table(name="translation_daily_usage")
public class TranslationDailyUsage {
    @Id private LocalDate usageDate;
    @Column(nullable=false) private int callCount;
}
