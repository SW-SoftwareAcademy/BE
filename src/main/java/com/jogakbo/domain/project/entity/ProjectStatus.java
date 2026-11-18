package com.jogakbo.domain.project.entity;

import java.util.Set;

public enum ProjectStatus {
    RECRUITING, PAYMENT, PRODUCTION, SHIPPED, FAILED, TAKEN_DOWN;

    public static final Set<ProjectStatus> VISIBLE_CONTENT = Set.of(RECRUITING, PAYMENT, PRODUCTION, SHIPPED, FAILED);
}
