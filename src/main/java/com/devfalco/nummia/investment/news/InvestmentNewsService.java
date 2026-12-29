package com.devfalco.nummia.investment.news;

import com.devfalco.nummia.common.exception.NotFoundException;
import com.devfalco.nummia.common.web.PageResponse;
import com.devfalco.nummia.household.HouseholdMemberRepository;
import com.devfalco.nummia.investment.InvestmentRepository;
import com.devfalco.nummia.notification.NotificationService;
import com.devfalco.nummia.notification.NotificationType;
import com.devfalco.nummia.notification.Severity;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class InvestmentNewsService {

    static final Duration KEEP = Duration.ofDays(90);
    static final int DIGEST_HEADLINES = 3;

    private final InvestmentNewsRepository repository;
    private final InvestmentRepository investments;
    private final UserRepository users;
    private final HouseholdMemberRepository members;
    private final NotificationService notifications;

    @Transactional(readOnly = true)
    public PageResponse<InvestmentNewsResponse> list(UUID ownerId, NewsTopic topic, boolean mine, Pageable pageable) {
        Holdings holdings = Holdings.of(investments.findByUserIdOrderByBalanceDesc(ownerId));
        Page<InvestmentNews> page;
        if (mine) {
            // O filtro lê o título, então é feito aqui; são só as notícias dos últimos KEEP.
            List<InvestmentNews> all = repository.findAllLatest(topic).stream()
                    .filter(n -> holdings.cover(n.getTopic(), n.getTitle()))
                    // Primeiro o que cita um ativo da pessoa; a ordem por data continua em cada grupo.
                    .sorted(Comparator.comparing(n -> holdings.citedIn(n.getTitle()).isEmpty())).toList();
            int from = (int) Math.min(pageable.getOffset(), all.size());
            page = new PageImpl<>(all.subList(from, Math.min(from + pageable.getPageSize(), all.size())),
                    pageable, all.size());
        } else {
            page = repository.findLatest(topic, pageable);
        }
        return PageResponse.of(page, n -> InvestmentNewsResponse.from(n, holdings));
    }

    @Transactional(readOnly = true)
    public boolean alertsEnabled(UUID userId) {
        return users.findById(userId).map(u -> u.isNewsAlertsEnabled()).orElse(false);
    }

    @Transactional
    public void setAlerts(UUID userId, boolean enabled) {
        users.findById(userId).orElseThrow(() -> NotFoundException.of("Usuário")).setNewsAlertsEnabled(enabled);
    }

    /** Guarda o que é novo, de veículo conhecido e com título sobre investimentos. Devolve quantas entraram. */
    @Transactional
    public int save(List<NewsFeedClient.Article> articles) {
        Instant now = Instant.now();
        int saved = 0;
        for (NewsFeedClient.Article a : articles) {
            String title = a.title();
            var source = NewsOutlet.nameOf(a.url());
            var topic = NewsTopic.of(title);
            if (source.isEmpty() || topic.isEmpty() || a.url().length() > InvestmentNews.MAX_URL
                    || title.length() > InvestmentNews.MAX_TITLE || a.publishedAt().isBefore(now.minus(KEEP))
                    || repository.existsByUrlOrTitle(a.url(), title)) {
                continue;
            }
            InvestmentNews n = new InvestmentNews();
            n.setUrl(a.url());
            n.setTitle(title);
            n.setSource(source.get());
            n.setTopic(topic.get());
            n.setPublishedAt(a.publishedAt().isAfter(now) ? now : a.publishedAt());
            repository.save(n);
            saved++;
        }
        repository.deleteOlderThan(now.minus(KEEP));
        return saved;
    }

    /**
     * Um aviso por dia com até três manchetes das últimas 24 horas, só para quem ativou. Na conta
     * família o sino é o do dono; quem não ativou não vê o aviso nem recebe no aparelho.
     */
    @Transactional
    public int sendDigest(LocalDate day) {
        List<InvestmentNews> headlines =
                pickHeadlines(repository.findByPublishedAtAfterOrderByPublishedAtDesc(Instant.now().minus(Duration.ofDays(1))));
        if (headlines.isEmpty()) return 0;
        String message = headlines.stream().map(n -> "%s (%s)".formatted(n.getTitle(), n.getSource()))
                .collect(Collectors.joining(" • "));
        int sent = 0;
        for (UUID owner : users.findIdsWithNewsAlerts().stream()
                .map(id -> members.findOwnerIdByMemberId(id).orElse(id)).distinct().toList()) {
            if (notifications.notify(owner, NotificationType.INVESTMENT_NEWS, Severity.INFO,
                    "Notícias de investimentos", message, "news:" + day).isPresent()) {
                sent++;
            }
        }
        return sent;
    }

    /** A mais nova de cada assunto, na ordem de NewsTopic; se faltar assunto, completa com as mais novas. */
    static List<InvestmentNews> pickHeadlines(List<InvestmentNews> newestFirst) {
        Map<NewsTopic, InvestmentNews> byTopic = new EnumMap<>(NewsTopic.class);
        newestFirst.forEach(n -> byTopic.putIfAbsent(n.getTopic(), n));
        List<InvestmentNews> picked = new ArrayList<>(byTopic.values());
        newestFirst.stream().filter(n -> !picked.contains(n)).forEach(picked::add);
        return picked.stream().limit(DIGEST_HEADLINES).toList();
    }
}
