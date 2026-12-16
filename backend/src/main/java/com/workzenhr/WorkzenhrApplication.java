package com.workzenhr;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * WorkZenHR backend entry point (skeleton).
 * Module packages (auth, tenant, payroll, employees, ...) are ported one by
 * one from D:\hrms\src\modules\{*} api/services/repositories.
 */
@SpringBootApplication
public class WorkzenhrApplication {

    public static void main(String[] args) {
        SpringApplication.run(WorkzenhrApplication.class, args);
    }
}
