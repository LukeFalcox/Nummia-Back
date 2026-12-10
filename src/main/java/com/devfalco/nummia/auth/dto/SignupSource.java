package com.devfalco.nummia.auth.dto;

/**
 * De onde veio o usuário que se cadastrou: parâmetros UTM do primeiro acesso ao site e o domínio
 * que o trouxe. Tudo opcional; valores longos são cortados e nunca impedem o cadastro.
 */
public record SignupSource(
        String source,
        String medium,
        String campaign,
        String content,
        String referrer
) {
}
