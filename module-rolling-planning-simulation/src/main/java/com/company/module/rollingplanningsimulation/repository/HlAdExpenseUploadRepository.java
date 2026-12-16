package com.company.module.rollingplanningsimulation.repository;
import com.company.module.rollingplanningsimulation.entity.HlAdExpenseUpload;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
public interface HlAdExpenseUploadRepository extends JpaRepository<HlAdExpenseUpload, Long> {
    Optional<HlAdExpenseUpload> findFirstByYmOrderByUploadIdDesc(String ym);
}
