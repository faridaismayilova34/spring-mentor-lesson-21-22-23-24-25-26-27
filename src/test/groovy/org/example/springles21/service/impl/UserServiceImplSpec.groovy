package org.example.springles21.service.impl

import org.example.springles21.dto.request.ChangePasswordRequestDto
import org.example.springles21.dto.request.UpdateRolesRequestDto
import org.example.springles21.dto.request.UserRequestDto
import org.example.springles21.entity.RoleEntity
import org.example.springles21.entity.UserEntity
import org.example.springles21.exception.BusinessRuleException
import org.example.springles21.exception.ResourceNotFoundException
import org.example.springles21.exception.UserAlreadyExistsException
import org.example.springles21.repository.UserRepository
import org.springframework.security.core.userdetails.UsernameNotFoundException
import org.springframework.security.crypto.password.PasswordEncoder
import spock.lang.Specification
import spock.lang.Subject

class UserServiceImplSpec extends Specification {

    UserRepository userRepository = Mock()
    PasswordEncoder passwordEncoder = Mock()

    @Subject
    UserServiceImpl userService = new UserServiceImpl(userRepository, passwordEncoder)

    // ---------- helpers ----------

    private static UserEntity buildUser(Long id, String userName, String password, List<String> roleNames) {
        UserEntity user = new UserEntity()
        user.id = id
        user.userName = userName
        user.password = password
        roleNames.each { String name ->
            RoleEntity role = new RoleEntity()
            role.roleName = name
            role.user = user
            user.roles.add(role)
        }
        return user
    }

    // ---------- loadUserByUsername ----------

    def "loadUserByUsername returns UserDetails with ROLE_ prefixed authorities"() {
        given:
        def user = buildUser(1L, "john", "encoded-pass", ["USER", "ADMIN"])
        userRepository.findByUserName("john") >> Optional.of(user)

        when:
        def result = userService.loadUserByUsername("john")

        then:
        result.username == "john"
        result.password == "encoded-pass"
        result.authorities*.authority as Set == ["ROLE_USER", "ROLE_ADMIN"] as Set
    }

    def "loadUserByUsername throws UsernameNotFoundException when user does not exist"() {
        given:
        userRepository.findByUserName("ghost") >> Optional.empty()

        when:
        userService.loadUserByUsername("ghost")

        then:
        def e = thrown(UsernameNotFoundException)
        e.message == "User ghost not found"
    }

    // ---------- addUser ----------

    def "addUser trims username, encodes password, saves and returns dto"() {
        given:
        def dto = UserRequestDto.builder()
                .userName("  john  ")
                .password("Secret1")
                .roles(["ADMIN"])
                .build()
        UserEntity captured = null

        when:
        def result = userService.addUser(dto)

        then:
        1 * userRepository.existsByUserName("john") >> false
        1 * passwordEncoder.encode("Secret1") >> "ENCODED"
        1 * userRepository.save(_ as UserEntity) >> { UserEntity u ->
            captured = u
            u.id = 10L
            return u
        }
        0 * _

        and:
        captured.userName == "john"
        captured.password == "ENCODED"
        captured.roles*.roleName == ["ADMIN"]
        captured.roles.every { it.user.is(captured) }

        and:
        result.id == 10L
        result.userName == "john"
        result.roles == ["ADMIN"]
    }

    def "addUser throws UserAlreadyExistsException when username is taken"() {
        given:
        def dto = UserRequestDto.builder().userName("john").password("Secret1").build()

        when:
        userService.addUser(dto)

        then:
        1 * userRepository.existsByUserName("john") >> true
        0 * passwordEncoder.encode(_)
        0 * userRepository.save(_)

        and:
        def e = thrown(UserAlreadyExistsException)
        e.message == "User with username john already exists"
    }

    def "addUser throws BusinessRuleException for unknown role and does not save"() {
        given:
        def dto = UserRequestDto.builder()
                .userName("john")
                .password("Secret1")
                .roles(["SUPERUSER"])
                .build()
        userRepository.existsByUserName("john") >> false

        when:
        userService.addUser(dto)

        then:
        0 * userRepository.save(_)

        and:
        def e = thrown(BusinessRuleException)
        e.message == "Unknown role: SUPERUSER. Allowed roles: USER, ADMIN"
    }

    def "addUser normalizes roles: #input -> #expected"() {
        given:
        def dto = UserRequestDto.builder()
                .userName("john")
                .password("Secret1")
                .roles(input)
                .build()
        userRepository.existsByUserName("john") >> false
        passwordEncoder.encode(_) >> "ENCODED"
        userRepository.save(_ as UserEntity) >> { UserEntity u -> u }

        when:
        def result = userService.addUser(dto)

        then:
        result.roles == expected

        where:
        input                   || expected
        null                    || ["USER"]
        []                      || ["USER"]
        ["", " ", null]         || ["USER"]
        ["admin"]               || ["ADMIN"]
        ["ROLE_USER"]           || ["USER"]
        [" role_admin "]        || ["ADMIN"]
        ["USER", "ADMIN"]       || ["USER", "ADMIN"]
        ["USER", "user"]        || ["USER"]
    }

    // ---------- getCurrentUser ----------

    def "getCurrentUser returns dto of existing user"() {
        given:
        userRepository.findByUserName("john") >> Optional.of(buildUser(1L, "john", "pw", ["USER"]))

        when:
        def result = userService.getCurrentUser("john")

        then:
        result.id == 1L
        result.userName == "john"
        result.roles == ["USER"]
    }

    def "getCurrentUser throws ResourceNotFoundException when user does not exist"() {
        given:
        userRepository.findByUserName("ghost") >> Optional.empty()

        when:
        userService.getCurrentUser("ghost")

        then:
        def e = thrown(ResourceNotFoundException)
        e.message == "User ghost not found"
    }

    // ---------- changePassword ----------

    def "changePassword encodes and saves new password when old password matches"() {
        given:
        def user = buildUser(1L, "john", "OLD-ENCODED", ["USER"])
        def dto = new ChangePasswordRequestDto("OldPass1", "NewPass1")

        when:
        userService.changePassword("john", dto)

        then:
        1 * userRepository.findByUserName("john") >> Optional.of(user)
        1 * passwordEncoder.matches("OldPass1", "OLD-ENCODED") >> true
        1 * passwordEncoder.encode("NewPass1") >> "NEW-ENCODED"
        1 * userRepository.save(user) >> user

        and:
        user.password == "NEW-ENCODED"
    }

    def "changePassword throws BusinessRuleException when old password is wrong"() {
        given:
        def user = buildUser(1L, "john", "OLD-ENCODED", ["USER"])
        def dto = new ChangePasswordRequestDto("Wrong1", "NewPass1")
        userRepository.findByUserName("john") >> Optional.of(user)

        when:
        userService.changePassword("john", dto)

        then:
        1 * passwordEncoder.matches("Wrong1", "OLD-ENCODED") >> false
        0 * passwordEncoder.encode(_)
        0 * userRepository.save(_)

        and:
        def e = thrown(BusinessRuleException)
        e.message == "Old password is incorrect"
        user.password == "OLD-ENCODED"
    }

    def "changePassword throws ResourceNotFoundException when user does not exist"() {
        given:
        userRepository.findByUserName("ghost") >> Optional.empty()

        when:
        userService.changePassword("ghost", new ChangePasswordRequestDto("a", "b"))

        then:
        0 * passwordEncoder.matches(_, _)
        0 * userRepository.save(_)

        and:
        thrown(ResourceNotFoundException)
    }

    // ---------- getAllUsers ----------

    def "getAllUsers maps every user to dto"() {
        given:
        userRepository.findAll() >> [
                buildUser(1L, "john", "pw", ["USER"]),
                buildUser(2L, "admin", "pw", ["USER", "ADMIN"])
        ]

        when:
        def result = userService.getAllUsers()

        then:
        result.size() == 2
        result*.userName == ["john", "admin"]
        result[1].roles == ["USER", "ADMIN"]
    }

    def "getAllUsers returns empty list when there are no users"() {
        given:
        userRepository.findAll() >> []

        expect:
        userService.getAllUsers().isEmpty()
    }

    // ---------- updateRoles ----------

    def "updateRoles replaces roles: removes missing and adds new ones"() {
        given:
        def user = buildUser(1L, "john", "pw", ["USER"])
        def dto = new UpdateRolesRequestDto(["ADMIN"])

        when:
        def result = userService.updateRoles(1L, dto)

        then:
        1 * userRepository.findById(1L) >> Optional.of(user)
        1 * userRepository.save(user) >> user

        and:
        result.roles == ["ADMIN"]
        user.roles.size() == 1
        user.roles[0].user.is(user)
    }

    def "updateRoles keeps existing role and does not duplicate it"() {
        given:
        def user = buildUser(1L, "john", "pw", ["USER"])
        def dto = new UpdateRolesRequestDto(["USER", "ADMIN"])
        userRepository.findById(1L) >> Optional.of(user)
        userRepository.save(user) >> user

        when:
        def result = userService.updateRoles(1L, dto)

        then:
        result.roles as Set == ["ADMIN", "USER"] as Set
        result.roles.size() == 2
        user.roles.count { it.roleName == "USER" } == 1
    }

    def "updateRoles removes roles that are not in the new list"() {
        given:
        def user = buildUser(1L, "john", "pw", ["USER", "ADMIN"])
        def dto = new UpdateRolesRequestDto(["USER"])
        userRepository.findById(1L) >> Optional.of(user)
        userRepository.save(user) >> user

        when:
        def result = userService.updateRoles(1L, dto)

        then:
        result.roles == ["USER"]
    }

    def "updateRoles falls back to USER when role list resolves to empty"() {
        given:
        def user = buildUser(1L, "john", "pw", ["ADMIN"])
        def dto = new UpdateRolesRequestDto([" "])
        userRepository.findById(1L) >> Optional.of(user)
        userRepository.save(user) >> user

        when:
        def result = userService.updateRoles(1L, dto)

        then:
        result.roles == ["USER"]
    }

    def "updateRoles throws ResourceNotFoundException when user does not exist"() {
        given:
        userRepository.findById(99L) >> Optional.empty()

        when:
        userService.updateRoles(99L, new UpdateRolesRequestDto(["ADMIN"]))

        then:
        0 * userRepository.save(_)

        and:
        def e = thrown(ResourceNotFoundException)
        e.message == "User with id 99 not found"
    }

    def "updateRoles throws BusinessRuleException for unknown role and leaves roles untouched"() {
        given:
        def user = buildUser(1L, "john", "pw", ["USER"])
        userRepository.findById(1L) >> Optional.of(user)

        when:
        userService.updateRoles(1L, new UpdateRolesRequestDto(["MANAGER"]))

        then:
        0 * userRepository.save(_)

        and:
        def e = thrown(BusinessRuleException)
        e.message.startsWith("Unknown role: MANAGER")
        user.roles*.roleName == ["USER"]
    }

    // ---------- deleteUser ----------

    def "deleteUser deletes another user"() {
        given:
        def target = buildUser(2L, "john", "pw", ["USER"])

        when:
        userService.deleteUser(2L, "admin")

        then:
        1 * userRepository.findById(2L) >> Optional.of(target)
        1 * userRepository.delete(target)
    }

    def "deleteUser throws BusinessRuleException when admin tries to delete themselves"() {
        given:
        def admin = buildUser(1L, "admin", "pw", ["ADMIN"])
        userRepository.findById(1L) >> Optional.of(admin)

        when:
        userService.deleteUser(1L, "admin")

        then:
        0 * userRepository.delete(_)

        and:
        def e = thrown(BusinessRuleException)
        e.message == "An admin cannot delete themselves"
    }

    def "deleteUser throws ResourceNotFoundException when user does not exist"() {
        given:
        userRepository.findById(99L) >> Optional.empty()

        when:
        userService.deleteUser(99L, "admin")

        then:
        0 * userRepository.delete(_)

        and:
        def e = thrown(ResourceNotFoundException)
        e.message == "User with id 99 not found"
    }
}