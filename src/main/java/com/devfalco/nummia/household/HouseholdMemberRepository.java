package com.devfalco.nummia.household;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HouseholdMemberRepository extends JpaRepository<HouseholdMember, UUID> {

    Optional<HouseholdMember> findByMemberId(UUID memberId);

    @Query("select m.ownerId from HouseholdMember m where m.memberId = :memberId")
    Optional<UUID> findOwnerIdByMemberId(UUID memberId);

    List<HouseholdMember> findByOwnerIdOrderByCreatedAt(UUID ownerId);

    long countByOwnerId(UUID ownerId);

    boolean existsByOwnerId(UUID ownerId);
}
