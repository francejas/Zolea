package com.zolea.backend.exceptions.ai;

/**
 * La IA no respondió: no hay clave, está apagada, se acabó la cuota o Gemini está caído (GH-69).
 * Responde 503 con un mensaje que manda a los filtros de siempre.
 */
public class AiUnavailableException extends RuntimeException {
    public AiUnavailableException(String message) {
        super(message);
    }
}
