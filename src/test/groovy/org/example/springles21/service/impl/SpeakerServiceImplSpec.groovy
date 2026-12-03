package org.example.springles21.service.impl

import org.example.springles21.dto.request.SpeakerRequestDto
import org.example.springles21.dto.response.SpeakerResponseDto
import org.example.springles21.dto.response.TalkResponseDto
import org.example.springles21.entity.Speaker
import org.example.springles21.entity.Talk
import org.example.springles21.exception.DuplicateResourceException
import org.example.springles21.exception.ResourceNotFoundException
import org.example.springles21.mapper.SpeakerMapper
import org.example.springles21.mapper.TalkMapper
import org.example.springles21.repository.SpeakerRepository
import org.example.springles21.repository.TalkRepository
import spock.lang.Specification
import spock.lang.Subject

class SpeakerServiceImplSpec extends Specification {

    SpeakerRepository speakerRepository = Mock()
    TalkRepository talkRepository = Mock()
    SpeakerMapper speakerMapper = Mock()
    TalkMapper talkMapper = Mock()

    @Subject
    SpeakerServiceImpl service = new SpeakerServiceImpl(speakerRepository, talkRepository, speakerMapper, talkMapper)

    private static Speaker speaker(Long id) {
        new Speaker(id: id, fullName: 'Ali Aliyev', email: 'ali@mail.com', company: 'Acme')
    }

    private static SpeakerResponseDto speakerDto(Long id) {
        new SpeakerResponseDto(id, 'Ali Aliyev', 'ali@mail.com', 'Acme')
    }

    // ---------------------------------------------------------------- createSpeaker

    def "createSpeaker saves and returns the speaker when the email is free"() {
        given:
        def request = new SpeakerRequestDto(fullName: 'Ali Aliyev', email: 'ali@mail.com', company: 'Acme')
        def entity = new Speaker(fullName: 'Ali Aliyev', email: 'ali@mail.com', company: 'Acme')
        def saved = speaker(1L)
        def response = speakerDto(1L)

        when:
        def result = service.createSpeaker(request)

        then:
        1 * speakerRepository.existsByEmail('ali@mail.com') >> false
        1 * speakerMapper.toEntity(request) >> entity
        1 * speakerRepository.save(entity) >> saved
        1 * speakerMapper.toDto(saved) >> response
        result == response
    }

    def "createSpeaker throws DuplicateResourceException when the email already exists"() {
        given:
        def request = new SpeakerRequestDto(fullName: 'Ali Aliyev', email: 'ali@mail.com', company: 'Acme')

        when:
        service.createSpeaker(request)

        then:
        1 * speakerRepository.existsByEmail('ali@mail.com') >> true
        0 * speakerMapper.toEntity(_)
        0 * speakerRepository.save(_)
        def ex = thrown(DuplicateResourceException)
        ex.message == 'Speaker with email ali@mail.com already exists'
    }

    // ---------------------------------------------------------------- getAllSpeakers

    def "getAllSpeakers returns all speakers mapped to DTOs"() {
        given:
        def speakers = [speaker(1L), speaker(2L)]
        def dtos = [speakerDto(1L), speakerDto(2L)]

        when:
        def result = service.getAllSpeakers()

        then:
        1 * speakerRepository.findAll() >> speakers
        1 * speakerMapper.toDtoList(speakers) >> dtos
        result == dtos
    }

    def "getAllSpeakers returns an empty list when there are no speakers"() {
        when:
        def result = service.getAllSpeakers()

        then:
        1 * speakerRepository.findAll() >> []
        1 * speakerMapper.toDtoList([]) >> []
        result.isEmpty()
    }

    // ---------------------------------------------------------------- getSpeakerById

    def "getSpeakerById returns the speaker when it exists"() {
        given:
        def entity = speaker(1L)
        def response = speakerDto(1L)

        when:
        def result = service.getSpeakerById(1L)

        then:
        1 * speakerRepository.findById(1L) >> Optional.of(entity)
        1 * speakerMapper.toDto(entity) >> response
        result == response
    }

    def "getSpeakerById throws ResourceNotFoundException when the speaker does not exist"() {
        when:
        service.getSpeakerById(99L)

        then:
        1 * speakerRepository.findById(99L) >> Optional.empty()
        0 * speakerMapper.toDto(_)
        def ex = thrown(ResourceNotFoundException)
        ex.message == 'Speaker with id 99 not found'
    }

    // ---------------------------------------------------------------- getTalksBySpeakerId

    def "getTalksBySpeakerId returns the talks of an existing speaker"() {
        given:
        def talks = [new Talk(id: 10L, title: 'Spring Boot Intro', room: 'A1', durationMinutes: 30)]
        def dtos = [new TalkResponseDto(10L, 'Spring Boot Intro', 'A1', 30, 1L, 'Ali Aliyev')]

        when:
        def result = service.getTalksBySpeakerId(1L)

        then:
        1 * speakerRepository.existsById(1L) >> true
        1 * talkRepository.findBySpeakerId(1L) >> talks
        1 * talkMapper.toDtoList(talks) >> dtos
        result == dtos
    }

    def "getTalksBySpeakerId throws ResourceNotFoundException when the speaker does not exist"() {
        when:
        service.getTalksBySpeakerId(99L)

        then:
        1 * speakerRepository.existsById(99L) >> false
        0 * talkRepository._
        0 * talkMapper._
        def ex = thrown(ResourceNotFoundException)
        ex.message == 'Speaker with id 99 not found'
    }
}