package com.workzenhr.modules.recruitment.application;

/** One {@code {stage, count}} entry of the analytics funnel (see {@code RecruitmentAnalyticsDTO}). */
public record FunnelStageDTO(String stage, long count) {}
