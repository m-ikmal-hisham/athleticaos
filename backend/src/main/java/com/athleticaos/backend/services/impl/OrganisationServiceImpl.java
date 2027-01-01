package com.athleticaos.backend.services.impl;

import com.athleticaos.backend.util.UrlSanitizer;

import com.athleticaos.backend.dtos.org.OrganisationCreateRequest;
import com.athleticaos.backend.dtos.org.OrganisationResponse;
import com.athleticaos.backend.dtos.org.OrganisationTreeNode;
import com.athleticaos.backend.dtos.org.OrganisationUpdateRequest;
import com.athleticaos.backend.entities.Organisation;
import com.athleticaos.backend.enums.OrganisationLevel;
import com.athleticaos.backend.repositories.OrganisationRepository;
import com.athleticaos.backend.repositories.TeamRepository;
import com.athleticaos.backend.repositories.PersonRepository;
import com.athleticaos.backend.repositories.OrganisationPersonRepository;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Person;
import com.athleticaos.backend.entities.OrganisationPerson;
import com.athleticaos.backend.dtos.person.RegisterPersonRequest;
import com.athleticaos.backend.dtos.team.PersonSummaryDTO;

import com.athleticaos.backend.audit.AuditLogger;
import com.athleticaos.backend.dtos.person.PossibleDuplicateCheck;
import com.athleticaos.backend.exceptions.DuplicateEmailException;
import com.athleticaos.backend.exceptions.EmailRequiredException;
import com.athleticaos.backend.exceptions.PossibleDuplicatePersonException;
import com.athleticaos.backend.services.AccessScopeService;
import com.athleticaos.backend.services.OrganisationService;
import com.athleticaos.backend.services.PersonDuplicateService;
import com.athleticaos.backend.services.UserService;
import com.athleticaos.backend.utils.EmailUtil;
import com.athleticaos.backend.utils.SlugGenerator;
import jakarta.persistence.EntityNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrganisationServiceImpl implements OrganisationService {

    private final OrganisationRepository organisationRepository;
    private final TeamRepository teamRepository;
    private final PersonRepository personRepository;
    private final OrganisationPersonRepository organisationPersonRepository;
    private final UserService userService;
    private final PersonDuplicateService personDuplicateService;
    private final AuditLogger auditLogger;
    private final ObjectProvider<HttpServletRequest> requestProvider;
    private final AccessScopeService accessScopeService;

    private static final java.util.regex.Pattern COUNTRY_CODE_PATTERN = java.util.regex.Pattern.compile("^[A-Z]{2}$");

    private static String normalizeCountryCodeOrNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim().toUpperCase(java.util.Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }

    @Transactional(readOnly = true)
    public List<OrganisationResponse> getAllOrganisations() {
        java.util.Set<UUID> accessibleIds = userService.getAccessibleOrgIdsForCurrentUser();

        List<Organisation> orgs;
        if (accessibleIds == null) {
            orgs = organisationRepository.findAllWithParentOrg();
        } else if (accessibleIds.isEmpty()) {
            orgs = java.util.Collections.emptyList();
        } else {
            orgs = organisationRepository.findAllByIdInWithParentOrg(accessibleIds);
        }

        return orgs.stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<com.athleticaos.backend.dtos.org.OrganisationOptionDTO> getOrganisationOptions() {
        java.util.Set<UUID> accessibleIds = userService.getAccessibleOrgIdsForCurrentUser();

        List<Organisation> orgs;
        if (accessibleIds == null) {
            orgs = organisationRepository.findAllWithParentOrg();
        } else if (accessibleIds.isEmpty()) {
            orgs = java.util.Collections.emptyList();
        } else {
            orgs = organisationRepository.findAllByIdInWithParentOrg(accessibleIds);
        }

        return orgs.stream()
                .map(o -> com.athleticaos.backend.dtos.org.OrganisationOptionDTO.builder()
                        .id(o.getId())
                        .name(o.getName())
                        .orgType(o.getOrgType())
                        .parentOrgId(o.getParentOrg() != null ? o.getParentOrg().getId() : null)
                        .build())
                .sorted(java.util.Comparator.comparing(
                        com.athleticaos.backend.dtos.org.OrganisationOptionDTO::getName,
                        java.util.Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .collect(Collectors.toList());
    }

    @SuppressWarnings("null")
    @Transactional(readOnly = true)
    public OrganisationResponse getOrganisationById(UUID id) {
        return organisationRepository.findById(id)
                .map(this::mapToResponse)
                .orElseThrow(() -> new EntityNotFoundException("Organisation not found"));
    }

    @Transactional
    @SuppressWarnings("null")
    public OrganisationResponse createOrganisation(OrganisationCreateRequest request) {
        log.info("Creating organisation: {}", request.getName());
        Organisation parent = null;
        if (request.getParentOrgId() != null) {
            parent = organisationRepository.findById(request.getParentOrgId())
                    .orElseThrow(() -> new EntityNotFoundException("Parent organisation not found"));
        }

        String slug = generateUniqueSlug(request.getName(), null);

        String orgState = request.getState();
        if (orgState == null && parent != null) {
            if (parent.getOrgLevel() == OrganisationLevel.STATE) {
                orgState = parent.getState() != null ? parent.getState() : parent.getName();
            } else if (parent.getParentOrg() != null
                    && parent.getParentOrg().getOrgLevel() == OrganisationLevel.STATE) {
                orgState = parent.getParentOrg().getState() != null ? parent.getParentOrg().getState()
                        : parent.getParentOrg().getName();
            } else if (parent.getOrgLevel() == OrganisationLevel.DIVISION
                    && request.getOrgLevel() == OrganisationLevel.CLUB) {
                // Special case for Sarawak: If parent is Division, we might need to look up if
                // that Division has a parent
                if (parent.getParentOrg() != null && parent.getParentOrg().getOrgLevel() == OrganisationLevel.STATE) {
                    orgState = parent.getParentOrg().getState() != null ? parent.getParentOrg().getState()
                            : parent.getParentOrg().getName();
                }
            }
            // Fallback: If parent has state set, use it
            if (orgState == null && parent.getState() != null) {
                orgState = parent.getState();
            }
        }

        Organisation org = Organisation.builder()
                .name(request.getName())
                .orgType(request.getOrgType())
                .orgLevel(request.getOrgLevel() != null ? request.getOrgLevel() : OrganisationLevel.CLUB)
                .parentOrg(parent)
                .state(orgState)
                .primaryColor(request.getPrimaryColor())
                .secondaryColor(request.getSecondaryColor())
                .tertiaryColor(request.getTertiaryColor())
                .quaternaryColor(request.getQuaternaryColor())
                .logoUrl(request.getLogoUrl())
                .accentColor(request.getAccentColor())
                .coverImageUrl(request.getCoverImageUrl())
                .addressLine1(request.getAddressLine1())
                .addressLine2(request.getAddressLine2())
                .postcode(request.getPostcode())
                .city(request.getCity())
                .stateCode(request.getStateCode())
                .countryCode(normalizeCountryCodeOrNull(request.getCountryCode()))
                .slug(slug)
                .status("Active")
                .build();

        validateHierarchy(org);

        return mapToResponse(organisationRepository.save(org));
    }

    @Transactional
    public List<OrganisationResponse> createBulkOrganisations(List<OrganisationCreateRequest> requests) {
        log.info("Creating bulk organisations: {} items", requests.size());
        return requests.stream()
                .map(this::createOrganisation)
                .collect(Collectors.toList());
    }

    @Transactional
    @SuppressWarnings("null")
    public OrganisationResponse updateOrganisation(UUID id, OrganisationUpdateRequest request) {
        log.info("Updating organisation: {}", id);
        Organisation org = organisationRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Organisation not found"));

        if (request.getName() != null) {
            org.setName(request.getName());
        }
        if (org.getSlug() == null || org.getSlug().trim().isEmpty()) {
            org.setSlug(generateUniqueSlug(org.getName(), org.getId()));
        }
        if (request.getOrgType() != null) {
            org.setOrgType(request.getOrgType());
        }
        if (request.getState() != null) {
            org.setState(request.getState());
        }
        if (request.getStatus() != null) {
            org.setStatus(request.getStatus());
        }
        if (request.getOrgLevel() != null) {
            org.setOrgLevel(request.getOrgLevel());
        }
        if (request.getPrimaryColor() != null) {
            org.setPrimaryColor(request.getPrimaryColor());
        }
        if (request.getSecondaryColor() != null) {
            org.setSecondaryColor(request.getSecondaryColor());
        }
        if (request.getTertiaryColor() != null) {
            org.setTertiaryColor(request.getTertiaryColor());
        }
        if (request.getQuaternaryColor() != null) {
            org.setQuaternaryColor(request.getQuaternaryColor());
        }
        if (request.getLogoUrl() != null) {
            org.setLogoUrl(request.getLogoUrl());
        }
        if (request.getAccentColor() != null) {
            org.setAccentColor(request.getAccentColor());
        }
        if (request.getCoverImageUrl() != null) {
            org.setCoverImageUrl(request.getCoverImageUrl());
        }
        if (request.getAddressLine1() != null) {
            org.setAddressLine1(request.getAddressLine1());
        }
        if (request.getAddressLine2() != null) {
            org.setAddressLine2(request.getAddressLine2());
        }
        if (request.getPostcode() != null) {
            org.setPostcode(request.getPostcode());
        }
        if (request.getCity() != null) {
            org.setCity(request.getCity());
        }
        String oldCountryCode = normalizeCountryCodeOrNull(org.getCountryCode());
        String updatedCountryCode = null;
        boolean countryCodeProvided = request.getCountryCode() != null;

        if (request.getStateCode() != null) {
            org.setStateCode(request.getStateCode());
        }
        if (countryCodeProvided) {
            updatedCountryCode = normalizeCountryCodeOrNull(request.getCountryCode());
            org.setCountryCode(updatedCountryCode);
        }

        // Handle Parent Org update and recursive state resolution
        if (request.getParentOrgId() != null) {
            Organisation newParent = organisationRepository.findById(request.getParentOrgId())
                    .orElseThrow(() -> new EntityNotFoundException("New parent organisation not found"));

            org.setParentOrg(newParent);

            // Re-calculate state based on new parent ONLY if request state is not provided
            if (request.getState() == null) {
                String orgState = null;
                if (newParent.getOrgLevel() == OrganisationLevel.STATE) {
                    orgState = newParent.getState() != null ? newParent.getState() : newParent.getName();
                } else if (newParent.getParentOrg() != null
                        && newParent.getParentOrg().getOrgLevel() == OrganisationLevel.STATE) {
                    orgState = newParent.getParentOrg().getState() != null ? newParent.getParentOrg().getState()
                            : newParent.getParentOrg().getName();
                } else if (newParent.getOrgLevel() == OrganisationLevel.DIVISION
                        && org.getOrgLevel() == OrganisationLevel.CLUB) {
                    // Special case for Sarawak: If parent is Division, we might need to look up if
                    // that Division has a parent
                    if (newParent.getParentOrg() != null
                            && newParent.getParentOrg().getOrgLevel() == OrganisationLevel.STATE) {
                        orgState = newParent.getParentOrg().getState() != null ? newParent.getParentOrg().getState()
                                : newParent.getParentOrg().getName();
                    }
                }

                // Fallback: If parent has state set, use it
                if (orgState == null && newParent.getState() != null) {
                    orgState = newParent.getState();
                }

                if (orgState != null) {
                    org.setState(orgState);
                }
            }
        }

        if (request.getTeamIds() != null && !request.getTeamIds().isEmpty()) {
            List<Team> teams = teamRepository.findAllById(request.getTeamIds());
            teams.forEach(t -> t.setOrganisation(org));
            teamRepository.saveAll(teams);
        }

        validateHierarchy(org);

        Organisation saved = organisationRepository.save(org);

        // Cascade countryCode change to teams whose country_code matched the effective old org country
        // (old org country, or 'MY' when NULL/empty, matching V179) or was NULL.
        // Skip cascade when the new countryCode is empty (e.g. a Continental body).
        if (countryCodeProvided
                && updatedCountryCode != null
                && COUNTRY_CODE_PATTERN.matcher(updatedCountryCode).matches()
                && !updatedCountryCode.equals(oldCountryCode)) {
            String effectiveOldCountry = oldCountryCode != null ? oldCountryCode : "MY";
            List<Team> orgTeams = teamRepository.findByOrganisationId(saved.getId());
            if (orgTeams != null && !orgTeams.isEmpty()) {
                List<Team> teamsToUpdate = new java.util.ArrayList<>();
                for (Team team : orgTeams) {
                    String currentTeamCountry = normalizeCountryCodeOrNull(team.getCountryCode());
                    boolean matchesOldOrNull = currentTeamCountry == null
                            || currentTeamCountry.equals(effectiveOldCountry);
                    if (matchesOldOrNull && !updatedCountryCode.equals(currentTeamCountry)) {
                        team.setCountryCode(updatedCountryCode);
                        teamsToUpdate.add(team);
                    }
                }
                if (!teamsToUpdate.isEmpty()) {
                    teamRepository.saveAll(teamsToUpdate);
                }
            }
        }

        return mapToResponse(saved);
    }

    private OrganisationResponse mapToResponse(Organisation org) {
        return OrganisationResponse.builder()
                .id(org.getId())
                .name(org.getName())
                .slug(org.getSlug())
                .type(org.getOrgType()) // Map orgType to type
                .parentOrgId(org.getParentOrg() != null ? org.getParentOrg().getId() : null)
                .primaryColor(org.getPrimaryColor())
                .secondaryColor(org.getSecondaryColor())
                .tertiaryColor(org.getTertiaryColor())
                .quaternaryColor(org.getQuaternaryColor())
                .logoUrl(UrlSanitizer.sanitize(org.getLogoUrl()))
                .accentColor(org.getAccentColor())
                .coverImageUrl(UrlSanitizer.sanitize(org.getCoverImageUrl()))
                .state(org.getState())
                .addressLine1(org.getAddressLine1())
                .addressLine2(org.getAddressLine2())
                .postcode(org.getPostcode())
                .city(org.getCity())
                .stateCode(org.getStateCode())
                .countryCode(org.getCountryCode())
                .status(org.getStatus())
                .orgLevel(org.getOrgLevel())
                .parentOrganisationName(org.getParentOrg() != null ? org.getParentOrg().getName() : null)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrganisationResponse> getCountries() {
        return organisationRepository.findByOrgLevel(OrganisationLevel.COUNTRY).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrganisationResponse> getStates(UUID countryId) {
        return organisationRepository.findByOrgLevelAndParentOrgId(OrganisationLevel.STATE, countryId).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrganisationResponse> getDivisions(UUID stateId) {
        return organisationRepository.findByOrgLevelAndParentOrgId(OrganisationLevel.DIVISION, stateId).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrganisationResponse> getDistricts(UUID stateId) {
        return organisationRepository.findByOrgLevelAndParentOrgId(OrganisationLevel.DISTRICT, stateId).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrganisationResponse> getChildren(UUID parentId) {
        return organisationRepository.findByParentOrgId(parentId).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Set<UUID> getAllDescendantIds(UUID parentId) {
        java.util.Set<UUID> descendantIds = new java.util.HashSet<>();
        java.util.Queue<UUID> queue = new java.util.LinkedList<>();

        queue.add(parentId);
        descendantIds.add(parentId); // Include self

        while (!queue.isEmpty()) {
            UUID currentId = queue.poll();
            List<Organisation> children = organisationRepository.findByParentOrgId(currentId);
            for (Organisation child : children) {
                if (!descendantIds.contains(child.getId())) {
                    descendantIds.add(child.getId());
                    queue.add(child.getId());
                }
            }
        }
        return descendantIds;
    }

    @Override
    @SuppressWarnings("null")
    @Transactional(readOnly = true)
    public Object getTree(UUID countryId) {
        Organisation country = organisationRepository.findById(countryId)
                .orElseThrow(() -> new EntityNotFoundException("Country not found"));

        if (country.getOrgLevel() != OrganisationLevel.COUNTRY) {
            throw new IllegalArgumentException("Requested organisation is not a COUNTRY");
        }

        // Fetch all organisations to build tree in memory (avoid N+1)
        List<Organisation> allOrgs = organisationRepository.findAll();

        return buildTree(country, allOrgs);
    }

    private OrganisationTreeNode buildTree(Organisation root, List<Organisation> allOrgs) {
        List<OrganisationTreeNode> children = allOrgs.stream()
                .filter(org -> org.getParentOrg() != null && org.getParentOrg().getId().equals(root.getId()))
                .map(child -> buildTree(child, allOrgs))
                .collect(Collectors.toList());

        return OrganisationTreeNode.builder()
                .id(root.getId())
                .name(root.getName())
                .orgLevel(root.getOrgLevel())
                .children(children.isEmpty() ? null : children)
                .build();
    }

    private void validateHierarchy(Organisation organisation) {
        OrganisationLevel level = organisation.getOrgLevel();
        Organisation parent = organisation.getParentOrg();

        if (level == null)
            return;

        switch (level) {
            case WORLD -> {
                if (parent != null) {
                    throw new IllegalArgumentException("WORLD may not have a parent organisation.");
                }
            }
            case CONTINENTAL -> {
                if (parent != null && parent.getOrgLevel() != OrganisationLevel.WORLD) {
                    throw new IllegalArgumentException("CONTINENTAL may only have a WORLD organisation as parent.");
                }
            }
            case REGIONAL -> {
                if (parent != null && parent.getOrgLevel() != OrganisationLevel.CONTINENTAL && parent.getOrgLevel() != OrganisationLevel.WORLD) {
                    throw new IllegalArgumentException("REGIONAL may only have a CONTINENTAL or WORLD organisation as parent.");
                }
            }
            case COUNTRY -> {
                if (parent != null && parent.getOrgLevel() != OrganisationLevel.REGIONAL && parent.getOrgLevel() != OrganisationLevel.CONTINENTAL && parent.getOrgLevel() != OrganisationLevel.WORLD) {
                    throw new IllegalArgumentException("COUNTRY may only have a REGIONAL, CONTINENTAL or WORLD organisation as parent.");
                }
            }
            case STATE -> {
                if (parent == null || parent.getOrgLevel() != OrganisationLevel.COUNTRY) {
                    // Relaxed: Just warn or allow null parent for now if needed, but keeping strict
                    // for State-Country link seems safe?
                    // Let's keep strict for State -> Country as that is standard.
                    if (parent != null && parent.getOrgLevel() != OrganisationLevel.COUNTRY) {
                        throw new IllegalArgumentException("STATE must have a COUNTRY as parent.");
                    }
                }
            }
            case DIVISION -> {
                // Relaxed: Divisions exist in Sarawak/Sabah, parent should be State.
                if (parent != null && parent.getOrgLevel() != OrganisationLevel.STATE) {
                    throw new IllegalArgumentException("DIVISION must have a STATE as parent.");
                }
            }
            // For DISTRICT, CLUB, SCHOOL, IPT -> We RELAX the rules to allow skipping levels.
            // e.g. Club -> State, or Club -> Division, or Club -> District.
            case DISTRICT -> {
                // No strict validation on parent level
            }
            case CLUB, SCHOOL, IPT -> {
                // No strict validation on parent level
            }
        }
    }

    String generateUniqueSlug(String name, UUID id) {
        String baseSlug = "";
        try {
            if (name != null && !name.trim().isEmpty()) {
                baseSlug = SlugGenerator.generateSlug(name);
            }
        } catch (IllegalArgumentException ignored) {
            baseSlug = "";
        }

        if (baseSlug.isEmpty()) {
            if (id != null) {
                baseSlug = "org-" + id.toString().substring(0, Math.min(8, id.toString().length()));
            } else {
                baseSlug = "org";
            }
        }

        String slug = baseSlug;
        int counter = 1;
        while (organisationRepository.findBySlug(slug).isPresent()) {
            slug = baseSlug + "-" + counter++;
        }
        return slug;
    }

    @Override
    @Transactional
    @SuppressWarnings("null")
    public void deleteOrganisation(UUID id) {
        log.info("Deleting organisation: {}", id);
        Organisation org = organisationRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Organisation not found with ID: " + id));

        // Check for child organisations
        List<Organisation> children = organisationRepository.findByParentOrgId(id);
        if (!children.isEmpty()) {
            throw new IllegalStateException("Cannot delete organisation because it has " + children.size()
                    + " sub-organisations. Please delete or move them first.");
        }

        // Check for teams
        List<Team> teams = teamRepository.findByOrganisation_IdIn(java.util.Collections.singleton(id));
        if (!teams.isEmpty()) {
            throw new IllegalStateException("Cannot delete organisation because it has " + teams.size()
                    + " teams associated with it. Please delete or move them first.");
        }

        organisationRepository.delete(org);
    }

    @Override
    @Transactional
    @SuppressWarnings("null")
    public PersonSummaryDTO registerPerson(UUID organisationId, RegisterPersonRequest request) {
        Organisation org = organisationRepository.findById(organisationId)
                .orElseThrow(() -> new EntityNotFoundException("Organisation not found with ID: " + organisationId));

        if (!accessScopeService.isOrganisationInScope(org.getId())) {
            UUID currentUserId = accessScopeService.getCurrentUserId();
            log.warn("Access denied for organisation outside accessible scope: userId={}, organisationId={}",
                    currentUserId, org.getId());
            throw new EntityNotFoundException("Organisation not found with ID: " + organisationId);
        }

        // Canonicalise gender before any identity validation or entity mutation
        String canonicalGender = com.athleticaos.backend.enums.Gender.from(request.getGender()).name();

        String normalizedEmail = EmailUtil.normalizeEmail(request.getEmail());
        if (normalizedEmail == null) {
            throw new EmailRequiredException();
        }
        if (personRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new DuplicateEmailException();
        }

        PossibleDuplicateCheck dupCheck = personDuplicateService.check(
                request.getFirstName(), request.getLastName(), request.getDob(), canonicalGender, null);
        if (dupCheck != null && dupCheck.hasMatches()) {
            if (!Boolean.TRUE.equals(request.getConfirmPossibleDuplicate())) {
                throw new PossibleDuplicatePersonException(dupCheck.visibleMatches(), dupCheck.otherOrganisationMatches());
            }
        }

        Person person = Person.builder()
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .recordVerificationStatus("UNVERIFIED")
                .dob(request.getDob())
                .gender(canonicalGender)
                .nationality(request.getNationality())
                .email(normalizedEmail)
                .nationalPlayerStatus(request.getNationalPlayerStatus())
                .build();

        person = personRepository.saveAndFlush(person);

        if (dupCheck != null && dupCheck.hasMatches() && Boolean.TRUE.equals(request.getConfirmPossibleDuplicate())) {
            final Person personForAudit = person;
            final int matchCount = dupCheck.visibleMatches().size();
            final int otherOrgMatches = dupCheck.otherOrganisationMatches();
            final HttpServletRequest currentRequest = requestProvider.getIfAvailable();
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        auditLogger.logPersonPossibleDuplicateOverride(personForAudit, matchCount, otherOrgMatches, currentRequest);
                    }
                });
            } else {
                auditLogger.logPersonPossibleDuplicateOverride(personForAudit, matchCount, otherOrgMatches, currentRequest);
            }
        }

        OrganisationPerson op = OrganisationPerson.builder()
                .organisation(org)
                .person(person)
                .build();
        organisationPersonRepository.save(op);

        return PersonSummaryDTO.builder()
                .id(person.getId().toString())
                .registrationNo(person.getRegistrationNo())
                .firstName(person.getFirstName())
                .lastName(person.getLastName())
                .email(person.getEmail())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PersonSummaryDTO> getPersonsByOrganisation(UUID organisationId) {
        return organisationPersonRepository.findByOrganisationIdOrHierarchy(organisationId).stream()
                .map(op -> {
                    Person p = op.getPerson();
                    return PersonSummaryDTO.builder()
                        .id(p.getId().toString())
                        .registrationNo(p.getRegistrationNo())
                        .firstName(p.getFirstName())
                        .lastName(p.getLastName())
                        .email(p.getEmail())
                        .build();
                })
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<PersonSummaryDTO> getPersonsByOrganisationInScope(UUID organisationId) {
        if (!accessScopeService.isOrganisationInScope(organisationId)) {
            UUID currentUserId = accessScopeService.getCurrentUserId();
            log.warn("Access denied for organisation persons outside accessible organisation scope: userId={}, organisationId={}",
                    currentUserId, organisationId);
            return java.util.Collections.emptyList();
        }
        return getPersonsByOrganisation(organisationId);
    }
}
