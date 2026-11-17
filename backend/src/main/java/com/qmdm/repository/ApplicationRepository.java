package com.qmdm.repository;

import com.qmdm.model.Application;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;
//@Repository
//public interface ApplicationRepository extends JpaRepository<Application, String> {
//}
@Repository
public interface ApplicationRepository extends JpaRepository<Application, String> {
    List<Application> findByNameContainingIgnoreCaseOrPkgContainingIgnoreCase(String name, String pkg);
    boolean existsByPkg(String pkg);
    Optional<Application> findByPkg(String pkg);
}
