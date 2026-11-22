package com.jogakbo.domain.project.entity;

public enum ProjectDisplayState {
    SURVEY, RECRUITING, PAYMENT, CLOSED, PAYMENT_COMPLETE, PRODUCTION, PRODUCTION_COMPLETE, SHIPPED, TAKEN_DOWN;

    public static ProjectDisplayState forViewer(Project project, boolean paid) {
        return switch (project.getStatus()) {
            case RECRUITING -> RECRUITING;
            case PAYMENT -> project.getPaymentCompletedAt() == null ? PAYMENT : paid ? PAYMENT_COMPLETE : CLOSED;
            case PRODUCTION -> paid ? production(project) : CLOSED;
            case SHIPPED -> paid ? SHIPPED : CLOSED;
            case FAILED -> CLOSED;
            case TAKEN_DOWN -> TAKEN_DOWN;
        };
    }

    private static ProjectDisplayState production(Project project) {
        return project.getProductionCompletedAt() == null ? PRODUCTION : PRODUCTION_COMPLETE;
    }
}
