package com.devfalco.nummia.survey;

import com.devfalco.nummia.security.CurrentUser;
import com.devfalco.nummia.survey.dto.SurveyAnswerRequest;
import com.devfalco.nummia.survey.dto.SurveyStatusResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Pesquisa", description = "Pesquisa curta sobre por que a pessoa usa o Nummia")
@RestController
@RequestMapping("/api/survey/usage")
@RequiredArgsConstructor
public class UsageSurveyController {

    private final UsageSurveyService service;
    private final CurrentUser currentUser;

    @Operation(summary = "Diz se a pesquisa deve ser mostrada agora")
    @GetMapping
    public SurveyStatusResponse status() {
        return new SurveyStatusResponse(service.pending(currentUser.id()));
    }

    @Operation(summary = "Salva a resposta (uma vez por pessoa)")
    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void answer(@Valid @RequestBody SurveyAnswerRequest request) {
        service.answer(currentUser.id(), request);
    }

    @Operation(summary = "A pessoa preferiu não responder: não pergunta de novo")
    @PostMapping("/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void dismiss() {
        service.dismiss(currentUser.id());
    }
}
