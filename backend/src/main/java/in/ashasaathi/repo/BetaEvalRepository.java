package in.ashasaathi.repo;

import in.ashasaathi.domain.BetaEvalRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BetaEvalRepository extends JpaRepository<BetaEvalRun, Long> {
    List<BetaEvalRun> findAllByOrderByIdDesc();
}
