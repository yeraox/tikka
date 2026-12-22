package com.tikka.catalog;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface EventRepository extends JpaRepository<Event, Long> {

	List<Event> findByStatusAndStartsAtAfterOrderByStartsAtAsc(String status, Instant after);

	@Query("select e from Event e join fetch e.venue where e.id = :id")
	Optional<Event> findWithVenueById(Long id);

}
