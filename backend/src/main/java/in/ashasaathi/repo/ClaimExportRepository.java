package in.ashasaathi.repo;

import in.ashasaathi.domain.ClaimExport;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ClaimExportRepository extends JpaRepository<ClaimExport, Long> {
    List<ClaimExport> findByMonthKeyOrderByExportedAtDescIdDesc(String monthKey);
    List<ClaimExport> findAllByOrderByExportedAtDescIdDesc();
}
