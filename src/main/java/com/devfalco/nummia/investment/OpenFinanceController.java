package com.devfalco.nummia.investment;

import com.devfalco.nummia.investment.dto.ConnectTokenRequest;
import com.devfalco.nummia.investment.dto.ConnectTokenResponse;
import com.devfalco.nummia.investment.dto.ConnectionResponse;
import com.devfalco.nummia.investment.dto.OpenFinanceStatusResponse;
import com.devfalco.nummia.investment.dto.RegisterConnectionRequest;
import com.devfalco.nummia.security.CurrentUser;
import com.devfalco.nummia.transaction.importer.BankFeedService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@Tag(name = "Open Finance", description = "Conexões com bancos e corretoras pela Pluggy")
@RestController
@RequestMapping("/api/open-finance")
@RequiredArgsConstructor
public class OpenFinanceController {

    private final OpenFinanceService service;
    private final BankFeedService feeds;
    private final CurrentUser currentUser;

    @Operation(summary = "Se o Open Finance está ligado e se o plano permite mais uma conexão")
    @GetMapping("/status")
    public OpenFinanceStatusResponse status() {
        return service.status(currentUser.dataOwnerId());
    }

    @GetMapping("/connections")
    public List<ConnectionResponse> connections() {
        return service.list(currentUser.dataOwnerId());
    }

    @Operation(summary = "Gera o token para abrir o widget Pluggy Connect")
    @PostMapping("/connect-token")
    public ConnectTokenResponse connectToken(@RequestBody(required = false) ConnectTokenRequest request) {
        return service.connectToken(currentUser.dataOwnerId(), request == null ? null : request.connectionId());
    }

    @Operation(summary = "Registra o item do widget (ou o código do MeuPluggy) e traz os investimentos")
    @PostMapping("/connections")
    @ResponseStatus(HttpStatus.CREATED)
    public ConnectionResponse register(@Valid @RequestBody RegisterConnectionRequest request) {
        return service.register(currentUser.dataOwnerId(), request.itemId().trim(), request.connectionId());
    }

    @Operation(summary = "Atualiza os investimentos da conexão e os extratos automáticos dela")
    @PostMapping("/connections/{id}/sync")
    public ConnectionResponse sync(@PathVariable UUID id) {
        ConnectionResponse synced = service.sync(currentUser.dataOwnerId(), id);
        feeds.syncConnection(id);
        return synced;
    }

    @Operation(summary = "Desconecta a instituição e apaga os investimentos trazidos por ela")
    @DeleteMapping("/connections/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(currentUser.dataOwnerId(), id);
    }
}
