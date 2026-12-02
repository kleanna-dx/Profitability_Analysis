package com.company.module.rollingplanningsimulation.repository;
import com.company.module.rollingplanningsimulation.entity.SalesPrice;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface SalesPriceRepository extends JpaRepository<SalesPrice, Long> {
    List<SalesPrice> findByYmAndDivisionOrderBySalesTypeAscProductTypeAscGradeNameAsc(String ym, String division);
}
