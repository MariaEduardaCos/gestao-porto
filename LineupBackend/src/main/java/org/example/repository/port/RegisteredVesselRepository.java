package org.example.repository.port;

import org.example.domain.port.RegisteredVesselEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface RegisteredVesselRepository extends JpaRepository<RegisteredVesselEntity, String> {
    // O cadastro não possui associações/cascatas. Retorna o número removido sem SELECT prévio.
    @Modifying
    @Query("delete from RegisteredVesselEntity v where v.imoCode = :imoCode")
    int deleteCatalogVessel(@Param("imoCode") String imoCode);
}

