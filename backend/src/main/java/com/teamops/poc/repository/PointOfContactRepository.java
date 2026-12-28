package com.teamops.poc.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import com.teamops.poc.entity.PointOfContact;

public interface PointOfContactRepository
		extends JpaRepository<PointOfContact, Long>, JpaSpecificationExecutor<PointOfContact> {

	@Query("select distinct c.companyName from PointOfContact c order by c.companyName")
	List<String> findCompanyNames();

	@Query("select distinct c.category from PointOfContact c where c.category is not null order by c.category")
	List<String> findCategories();

}
