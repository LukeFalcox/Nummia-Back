package com.devfalco.nummia.investment.news;

import com.devfalco.nummia.common.exception.NotFoundException;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Últimos vídeos dos canais de investimento. Ficam só na memória, renovados de hora em hora: os
 * termos do YouTube não deixam guardar os dados por mais de 30 dias.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InvestmentVideoService {

    private static final Duration KEEP = Duration.ofDays(30);

    /** @param hidden canal que a pessoa escolheu não ver */
    public record Channel(VideoChannel id, String name, boolean hidden) {
    }

    /** @param available falso enquanto a chave do YouTube não estiver configurada */
    public record Videos(boolean available, List<Channel> channels, List<YoutubeClient.Video> videos) {
    }

    private final YoutubeClient client;
    private final UserRepository users;
    private final Map<VideoChannel, List<YoutubeClient.Video>> latest = new ConcurrentHashMap<>();

    @Scheduled(initialDelayString = "PT30S", fixedDelayString = "PT1H")
    public void refresh() {
        if (!client.configured()) return;
        for (VideoChannel channel : VideoChannel.values()) {
            try {
                latest.put(channel, client.latest(channel));
            } catch (RuntimeException e) {
                // Continua com os vídeos da busca anterior.
                log.warn("Não deu para buscar os vídeos de {}: {}", channel.label(), e.getMessage());
            }
        }
        log.info("Vídeos de investimentos: {} de {} canais", latest.values().stream().mapToInt(List::size).sum(),
                latest.size());
    }

    @Transactional(readOnly = true)
    public Videos list(UUID userId) {
        Set<String> hidden = users.findById(userId)
                .map(u -> Set.of(u.getHiddenVideoChannels().split(","))).orElse(Set.of());
        Instant oldest = Instant.now().minus(KEEP);
        return new Videos(client.configured(),
                Arrays.stream(VideoChannel.values())
                        .map(c -> new Channel(c, c.label(), hidden.contains(c.name()))).toList(),
                latest.values().stream().flatMap(Collection::stream)
                        .filter(v -> v.publishedAt().isAfter(oldest))
                        .sorted(Comparator.comparing(YoutubeClient.Video::publishedAt).reversed()).toList());
    }

    @Transactional
    public void hide(UUID userId, Set<VideoChannel> channels) {
        users.findById(userId).orElseThrow(() -> NotFoundException.of("Usuário"))
                .setHiddenVideoChannels(channels.stream().map(Enum::name).sorted().collect(Collectors.joining(",")));
    }
}
