package com.company.module.rollingplanningsimulation.repository;
import com.company.module.rollingplanningsimulation.entity.PwMonthBasis;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
public interface PwMonthBasisRepository extends JpaRepository<PwMonthBasis, Long> {
    Optional<PwMonthBasis> findFirstByYm(String ym);
    List<PwMonthBasis> findByYmStartingWithOrderByYmAsc(String yearPrefix);
}
