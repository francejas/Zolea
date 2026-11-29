/**
 * La inteligencia artificial de Zolea (GH-69): el resumen de las reseñas de un balneario y la
 * búsqueda con una frase de la Portada.
 *
 * <p>Está armada como el cobro: {@link com.zolea.backend.ai.AiAssistant} declara lo que la
 * aplicación necesita y {@link com.zolea.backend.ai.GeminiAssistant} es <b>el único archivo del
 * proyecto que sabe que la IA es Gemini</b>. Las pruebas la reemplazan por una de mentira.
 *
 * <p>Dos reglas atraviesan todo el paquete:
 * <ul>
 *   <li><b>Solo datos públicos.</b> En el nivel gratuito Google usa lo que se le manda y puede
 *       leerlo una persona: a Gemini van el texto y el puntaje de cada reseña, la frase de la
 *       búsqueda y el catálogo de servicios. Nunca un nombre, un email ni nada de una cuenta. Los
 *       tipos de este paquete no tienen dónde llevarlos.</li>
 *   <li><b>La aplicación anda sin IA.</b> Sin clave, con la IA apagada, sin cuota o con Gemini
 *       caído, cada operación devuelve vacío en vez de fallar, como {@code findPayment}.</li>
 * </ul>
 */
package com.zolea.backend.ai;
