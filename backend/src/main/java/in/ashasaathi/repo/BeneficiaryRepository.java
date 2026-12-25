package in.ashasaathi.repo;

import in.ashasaathi.domain.Beneficiary;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface BeneficiaryRepository extends JpaRepository<Beneficiary, Long> {
    List<Beneficiary> findByHighRiskTrue();
    List<Beneficiary> findByMotherId(Long motherId);
    List<Beneficiary> findAllByOrderByIdDesc();
}
