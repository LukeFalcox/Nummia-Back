package com.devfalco.nummia.survey.dto;

import com.devfalco.nummia.survey.UsageReason;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.Set;

public record SurveyAnswerRequest(
        @NotEmpty(message = "Escolha pelo menos um motivo.")
        @Size(max = 3, message = "Escolha até 3 motivos.")
        Set<UsageReason> reasons,
        @Size(max = 200) String otherReason,
        @Size(max = 500) String missing
) {
}
