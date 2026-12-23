package com.devfalco.nummia.auth;

/** Publicado no cadastro; os ouvintes agem depois que a conta foi gravada. */
public record UserRegisteredEvent(String email, String name) {
}
