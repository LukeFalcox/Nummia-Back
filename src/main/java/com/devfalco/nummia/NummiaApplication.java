package com.devfalco.nummia;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.TimeZone;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
@EnableAsync
public class NummiaApplication {

	/**
	 * Fuso dos usuários. Datas como "hoje" e "mês atual" (LocalDate.now(), YearMonth.now()) e os
	 * horários das rotinas agendadas seguem este fuso, e não o do servidor (UTC no Render).
	 * Instantes continuam gravados em UTC no banco (hibernate.jdbc.time_zone).
	 */
	public static final String ZONE = "America/Sao_Paulo";

	public static void main(String[] args) {
		TimeZone.setDefault(TimeZone.getTimeZone(ZONE));
		SpringApplication.run(NummiaApplication.class, args);
	}

}
