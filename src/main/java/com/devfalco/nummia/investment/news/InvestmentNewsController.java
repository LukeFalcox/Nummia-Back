package com.devfalco.nummia.investment.news;

import com.devfalco.nummia.common.web.PageResponse;
import com.devfalco.nummia.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@Tag(name = "Notícias de investimentos", description = "Manchetes com link para o veículo e aviso diário opcional")
@RestController
@RequestMapping("/api/investments/news")
@RequiredArgsConstructor
public class InvestmentNewsController {

    public record Alerts(@NotNull Boolean enabled) {
    }

    public record HiddenChannels(@NotNull Set<@NotNull VideoChannel> channels) {
    }

    private final InvestmentNewsService service;
    private final InvestmentVideoService videos;
    private final CurrentUser currentUser;

    @Operation(summary = "Notícias, das mais novas para as mais antigas",
            description = "`mine=true` traz só o que tem a ver com a carteira da pessoa")
    @GetMapping
    public PageResponse<InvestmentNewsResponse> list(@RequestParam(required = false) NewsTopic topic,
                                                     @RequestParam(defaultValue = "false") boolean mine,
                                                     @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        return service.list(currentUser.dataOwnerId(), topic, mine, PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 50)));
    }

    @Operation(summary = "Últimos vídeos dos canais de investimento do YouTube e os canais que a pessoa escondeu")
    @GetMapping("/videos")
    public InvestmentVideoService.Videos videos() {
        return videos.list(currentUser.id());
    }

    @Operation(summary = "Troca a lista de canais que a pessoa não quer ver")
    @PutMapping("/videos/hidden")
    public HiddenChannels hideChannels(@Valid @RequestBody HiddenChannels request) {
        videos.hide(currentUser.id(), request.channels());
        return request;
    }

    @Operation(summary = "Se a pessoa recebe o aviso diário de notícias")
    @GetMapping("/alerts")
    public Alerts alerts() {
        return new Alerts(service.alertsEnabled(currentUser.id()));
    }

    @Operation(summary = "Liga ou desliga o aviso diário de notícias")
    @PutMapping("/alerts")
    public Alerts setAlerts(@Valid @RequestBody Alerts request) {
        service.setAlerts(currentUser.id(), request.enabled());
        return request;
    }
}
