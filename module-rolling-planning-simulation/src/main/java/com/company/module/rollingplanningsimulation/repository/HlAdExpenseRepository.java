package com.company.module.rollingplanningsimulation.repository;
import com.company.module.rollingplanningsimulation.entity.HlAdExpense;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
public interface HlAdExpenseRepository extends JpaRepository<HlAdExpense, Long> {
    List<HlAdExpense> findByYmOrderByRowNoAscExpenseIdAsc(String ym);

    @Query("select distinct e.salesTeam from HlAdExpense e where e.salesTeam is not null order by e.salesTeam")
    List<String> findTeams();

    @Query("select distinct e.channel from HlAdExpense e where e.channel is not null order by e.channel")
    List<String> findChannels();
}
