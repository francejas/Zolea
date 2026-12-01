package com.zolea.backend.repositories;


import com.zolea.backend.models.Resort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface ResortRepository extends JpaRepository<Resort,Long> {
    Optional<Resort> findByName(String name);
    Optional<Resort> findByAdminEmail(String adminEmail);

    /** Los balnearios que hoy se muestran al público. Un balneario desactivado no se lista. */
    List<Resort> findByIsActiveTrue();

    /**
     * Los balnearios que ofrecen una amenidad. Se usa al borrarla, para desvincularla primero:
     * borrar una fila a la que otra tabla apunta falla con un error de integridad.
     */
    List<Resort> findByAmenities_IdAmenity(Long idAmenity);

    /**
     * Guarda el resumen de las reseñas (GH-69). Es una actualización de esa sola columna y no un
     * {@code save} del balneario: el resumen se escribe aparte, después de la reseña, y un
     * {@code save} pisaría lo que el administrador hubiera cambiado en el medio.
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Resort r SET r.reviewSummary = :summary WHERE r.idResort = :resortId")
    int updateReviewSummary(@Param("resortId") Long resortId, @Param("summary") String summary);
}

