package com.tikka.catalog;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface EventZoneRepository extends JpaRepository<EventZone, Long> {

	@Query("select ez from EventZone ez join fetch ez.zone where ez.event.id = :eventId order by ez.id")
	List<EventZone> findByEventId(Long eventId);

}
