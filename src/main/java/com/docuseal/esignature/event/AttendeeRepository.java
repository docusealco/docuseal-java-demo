package com.docuseal.esignature.event;

import com.docuseal.esignature.document.Submitter;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AttendeeRepository extends JpaRepository<Attendee, Long> {

  @EntityGraph(attributePaths = "submitter")
  Slice<Attendee> findByEventId(Long eventId, Pageable pageable);

  @EntityGraph(attributePaths = "event")
  Optional<Attendee> findBySubmitter(Submitter submitter);

  @EntityGraph(attributePaths = "submitter")
  Optional<Attendee> findByEventIdAndSubmitterSlug(Long eventId, String slug);

  boolean existsByEventIdAndEmail(Long eventId, String email);

  @Query(
      """
      select a.event.id as eventId, count(a) as attendees, count(s.completedAt) as signed
      from Attendee a join a.submitter s
      where a.event.id in :eventIds
      group by a.event.id
      """)
  List<EventCounts> countByEventIds(Collection<Long> eventIds);

  interface EventCounts {
    Long getEventId();

    long getAttendees();

    long getSigned();
  }
}
