package com.devfalco.nummia.survey;

import com.devfalco.nummia.common.exception.ConflictException;
import com.devfalco.nummia.common.exception.NotFoundException;
import com.devfalco.nummia.survey.dto.SurveyAnswerRequest;
import com.devfalco.nummia.user.User;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Pesquisa curta "por que você usa o Nummia". Aparece uma vez, a partir de um dia depois do
 * cadastro, e some para sempre quando a pessoa responde ou dispensa.
 */
@Service
@RequiredArgsConstructor
public class UsageSurveyService {

    /** Tempo de conta antes de perguntar: a pessoa já usou o app pelo menos um pouco. */
    static final Duration MIN_ACCOUNT_AGE = Duration.ofDays(1);

    private final UsageSurveyRepository surveys;
    private final UserRepository users;

    @Transactional(readOnly = true)
    public boolean pending(UUID userId) {
        User user = users.findById(userId).orElseThrow(() -> new NotFoundException("Usuário não encontrado."));
        boolean oldEnough = user.getCreatedAt() != null
                && user.getCreatedAt().isBefore(Instant.now().minus(MIN_ACCOUNT_AGE));
        return oldEnough && !surveys.existsByUserId(userId);
    }

    @Transactional
    public void answer(UUID userId, SurveyAnswerRequest request) {
        UsageSurvey survey = newSurvey(userId);
        survey.setReasons(request.reasons().stream().sorted().map(Enum::name).collect(Collectors.joining(",")));
        if (request.reasons().contains(UsageReason.OUTRO)) {
            survey.setOtherReason(clean(request.otherReason()));
        }
        survey.setMissing(clean(request.missing()));
        surveys.save(survey);
    }

    @Transactional
    public void dismiss(UUID userId) {
        UsageSurvey survey = newSurvey(userId);
        survey.setDismissed(true);
        surveys.save(survey);
    }

    private UsageSurvey newSurvey(UUID userId) {
        if (surveys.existsByUserId(userId)) {
            throw new ConflictException("A pesquisa já foi respondida.");
        }
        UsageSurvey survey = new UsageSurvey();
        survey.setUserId(userId);
        return survey;
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
