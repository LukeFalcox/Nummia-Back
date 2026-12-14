package com.devfalco.nummia.survey;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface UsageSurveyRepository extends JpaRepository<UsageSurvey, UUID> {

    boolean existsByUserId(UUID userId);
}
