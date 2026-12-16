package com.company.module.rollingplanningsimulation.repository;
import com.company.module.rollingplanningsimulation.entity.HlAdExpense;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface HlAdExpenseRepository extends JpaRepository<HlAdExpense, Long> {
    List<HlAdExpense> findByYmOrderByRowNoAscExpenseIdAsc(String ym);
}
