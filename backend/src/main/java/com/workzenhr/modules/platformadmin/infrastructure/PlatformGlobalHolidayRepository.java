package com.workzenhr.modules.platformadmin.infrastructure;

import com.workzenhr.modules.platformadmin.domain.PlatformGlobalHoliday;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PlatformGlobalHolidayRepository extends JpaRepository<PlatformGlobalHoliday, String> {
    List<PlatformGlobalHoliday> findByHolidayYearOrderByHolidayDateAsc(int holidayYear);
    List<PlatformGlobalHoliday> findAllByOrderByHolidayDateAsc();
}
