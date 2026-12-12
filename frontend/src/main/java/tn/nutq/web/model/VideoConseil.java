package tn.nutq.web.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.io.Serializable;

/**
 * Nutq Plus : vidéo YouTube choisie par le moteur IA pour corriger la faute de l'enfant.
 * urlIntegration : adresse youtube-nocookie à mettre dans une iframe ; url : la vidéo sur YouTube (source affichée).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VideoConseil(String idYoutube, String url, String urlIntegration, String titre) implements Serializable {
}
