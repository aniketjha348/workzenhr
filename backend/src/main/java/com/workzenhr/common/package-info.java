/**
 * Shared kernel — sab modules is par depend kar sakte hain.
 * Yahan sirf chhote cross-cutting types rahenge (ApiResponse, BusinessException).
 * Business logic YAHAN NAHI aayegi — wo hamesha module ke andar rahegi,
 * taaki baad me module as service nikal jaye to common sirf contract bache.
 */
package com.workzenhr.common;
