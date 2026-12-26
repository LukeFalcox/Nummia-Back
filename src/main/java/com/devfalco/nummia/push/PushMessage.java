package com.devfalco.nummia.push;

/**
 * O que o service worker mostra na tela do aparelho.
 *
 * @param url tela aberta ao tocar, relativa ao site
 * @param tag um aviso novo com a mesma marca substitui o anterior
 */
public record PushMessage(String title, String body, String url, String tag) {
}
