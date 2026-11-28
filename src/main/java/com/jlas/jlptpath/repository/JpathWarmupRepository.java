package com.jlas.jlptpath.repository;

import com.jlas.jlptpath.entity.JpathWarmup;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpathWarmupRepository extends JpaRepository<JpathWarmup, JpathWarmup.Key> {
    List<JpathWarmup> findByPathIdOrderBySkill(Long pathId);
}
