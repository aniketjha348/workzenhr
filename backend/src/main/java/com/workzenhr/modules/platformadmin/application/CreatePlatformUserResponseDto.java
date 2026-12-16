package com.workzenhr.modules.platformadmin.application;

/** TS return shape {@code { user, tempPassword }} for platform-user invite. */
public record CreatePlatformUserResponseDto(PlatformUserDto user, String tempPassword) {
}
