package com.matthewbulkley.twogether.game.service;

import com.matthewbulkley.twogether.game.model.Lobby;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Plain instantiation, no Spring context - LobbyService is a constructor-free POJO service. */
class LobbyServiceTest {

    private LobbyService lobbyService;

    @BeforeEach
    void setUp() {
        lobbyService = new LobbyService();
    }

    @Test
    void createStartsAOneMemberLobbyWithTheCreatorAsHost() {
        LobbyService.JoinResult result = lobbyService.create("Alex", false);

        assertThat(result.lobby().getMembers()).hasSize(1);
        assertThat(result.lobby().getMembers().get(0).isHost()).isTrue();
        assertThat(result.lobby().getMembers().get(0).isConnected()).isTrue();
        assertThat(result.lobby().getMembers().get(0).getPlayerId()).isEqualTo(result.playerId());
        assertThat(result.lobby().isPublic()).isFalse();
    }

    @Test
    void joinRejectsAThirdMember() {
        LobbyService.JoinResult host = lobbyService.create("Alex", false);
        String code = host.lobby().getCode();
        lobbyService.join(code, "Sam");

        assertThatThrownBy(() -> lobbyService.join(code, "Jo"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("full");
    }

    @Test
    void joinRejectsAnAlreadyStartedLobby() {
        LobbyService.JoinResult host = lobbyService.create("Alex", false);
        String code = host.lobby().getCode();
        lobbyService.join(code, "Sam");
        lobbyService.markStarted(code, UUID.randomUUID());

        assertThatThrownBy(() -> lobbyService.join(code, "Jo"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("started");
    }

    @Test
    void getUnknownCodeThrowsLobbyNotFound() {
        assertThatThrownBy(() -> lobbyService.get("ZZZZZ"))
                .isInstanceOf(LobbyNotFoundException.class);
    }

    @Test
    void validateReadyToStartRequiresBothSeatsFilled() {
        LobbyService.JoinResult host = lobbyService.create("Alex", false);
        String code = host.lobby().getCode();

        assertThatThrownBy(() -> lobbyService.validateReadyToStart(code, host.playerId()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Waiting");

        lobbyService.join(code, "Sam");
        lobbyService.validateReadyToStart(code, host.playerId()); // does not throw
    }

    @Test
    void validateReadyToStartRejectsANonHostRequester() {
        LobbyService.JoinResult host = lobbyService.create("Alex", false);
        String code = host.lobby().getCode();
        LobbyService.JoinResult other = lobbyService.join(code, "Sam");

        assertThatThrownBy(() -> lobbyService.validateReadyToStart(code, other.playerId()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("host");
    }

    @Test
    void validateReadyForRematchRequiresTheLobbyToHaveAlreadyStarted() {
        LobbyService.JoinResult host = lobbyService.create("Alex", false);
        String code = host.lobby().getCode();
        lobbyService.join(code, "Sam");

        assertThatThrownBy(() -> lobbyService.validateReadyForRematch(code, host.playerId()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("hasn't played");

        lobbyService.markStarted(code, UUID.randomUUID());
        lobbyService.validateReadyForRematch(code, host.playerId()); // does not throw
    }

    @Test
    void validateReadyForRematchRejectsANonHostRequester() {
        LobbyService.JoinResult host = lobbyService.create("Alex", false);
        String code = host.lobby().getCode();
        LobbyService.JoinResult other = lobbyService.join(code, "Sam");
        lobbyService.markStarted(code, UUID.randomUUID());

        assertThatThrownBy(() -> lobbyService.validateReadyForRematch(code, other.playerId()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("host");
    }

    @Test
    void markRematchReplacesTheGameIdWithoutClearingTheRoomOrMembers() {
        LobbyService.JoinResult host = lobbyService.create("Alex", false);
        String code = host.lobby().getCode();
        lobbyService.join(code, "Sam");
        UUID firstGameId = UUID.randomUUID();
        lobbyService.markStarted(code, firstGameId);

        UUID secondGameId = UUID.randomUUID();
        Lobby updated = lobbyService.markRematch(code, secondGameId);

        assertThat(updated.getGameId()).isEqualTo(secondGameId);
        assertThat(updated.getGameId()).isNotEqualTo(firstGameId);
        assertThat(updated.isStarted()).isTrue();
        assertThat(updated.getMembers()).hasSize(2); // same two players, same room
    }

    @Test
    void leaveReassignsHostWhenTheHostLeaves() {
        LobbyService.JoinResult host = lobbyService.create("Alex", false);
        String code = host.lobby().getCode();
        LobbyService.JoinResult other = lobbyService.join(code, "Sam");

        Lobby afterLeave = lobbyService.leave(code, host.playerId());

        assertThat(afterLeave.getMembers()).hasSize(1);
        assertThat(afterLeave.findMember(other.playerId()).orElseThrow().isHost()).isTrue();
    }

    @Test
    void leaveDeletesAnEmptyLobby() {
        LobbyService.JoinResult host = lobbyService.create("Alex", false);
        String code = host.lobby().getCode();

        Lobby afterLeave = lobbyService.leave(code, host.playerId());

        assertThat(afterLeave).isNull();
        assertThatThrownBy(() -> lobbyService.get(code)).isInstanceOf(LobbyNotFoundException.class);
    }

    @Test
    void createRejectsABlankPlayerName() {
        assertThatThrownBy(() -> lobbyService.create("   ", false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("name");
    }

    @Test
    void listPublicLobbiesOnlyReturnsPublicJoinableOnes() {
        LobbyService.JoinResult publicOpen = lobbyService.create("Alex", true);
        lobbyService.create("Sam", false); // private - should never show up

        LobbyService.JoinResult publicFull = lobbyService.create("Jo", true);
        lobbyService.join(publicFull.lobby().getCode(), "Kim"); // now full - no longer joinable

        LobbyService.JoinResult publicStarted = lobbyService.create("Lee", true);
        lobbyService.join(publicStarted.lobby().getCode(), "Mo");
        lobbyService.markStarted(publicStarted.lobby().getCode(), UUID.randomUUID());

        var listed = lobbyService.listPublicLobbies();

        assertThat(listed).hasSize(1);
        assertThat(listed.get(0).getCode()).isEqualTo(publicOpen.lobby().getCode());
    }

    @Test
    void listPublicLobbiesIsEmptyWhenThereAreNoPublicLobbies() {
        lobbyService.create("Alex", false);
        assertThat(lobbyService.listPublicLobbies()).isEmpty();
    }

    // Regression coverage for the real "duplicate, phantom lobby" bug: a
    // host creates a public lobby, abandons it (closes the tab without
    // ever calling /leave) - their socket drops, markDisconnected fires,
    // and the lobby used to keep showing up in the public listing as a
    // "live" game for up to 6 hours even though nobody was in it.

    @Test
    void listPublicLobbiesHidesALobbyNobodyIsCurrentlyConnectedTo() {
        LobbyService.JoinResult host = lobbyService.create("Alex", true);
        assertThat(lobbyService.listPublicLobbies()).hasSize(1); // visible while the host is "connected"

        lobbyService.markDisconnected(host.lobby().getCode(), host.playerId());

        assertThat(lobbyService.listPublicLobbies()).isEmpty();
    }

    @Test
    void listPublicLobbiesShowsALobbyAgainAfterItReconnects() {
        LobbyService.JoinResult host = lobbyService.create("Alex", true);
        lobbyService.markDisconnected(host.lobby().getCode(), host.playerId());
        assertThat(lobbyService.listPublicLobbies()).isEmpty();

        lobbyService.markConnected(host.lobby().getCode(), host.playerId());

        assertThat(lobbyService.listPublicLobbies()).hasSize(1);
    }

    @Test
    void aLobbyIsNotTreatedAsAbandonedIfOnlyOneOfTwoMembersDisconnects() {
        // A full 2-member lobby is already excluded from listPublicLobbies
        // by the pre-existing isJoinable() check (no room for a third
        // player), so the meaningful thing to verify here is that it isn't
        // ALSO marked abandoned while one member is just waiting on the
        // other to reconnect.
        LobbyService.JoinResult host = lobbyService.create("Alex", true);
        lobbyService.join(host.lobby().getCode(), "Sam");

        lobbyService.markDisconnected(host.lobby().getCode(), host.playerId());
        lobbyService.evictAbandonedLobbies();

        assertThat(lobbyService.get(host.lobby().getCode())).isNotNull();
    }

    @Test
    void evictAbandonedLobbiesDoesNotRemoveAFreshlyDisconnectedLobby() {
        LobbyService.JoinResult host = lobbyService.create("Alex", false);
        lobbyService.markDisconnected(host.lobby().getCode(), host.playerId());

        lobbyService.evictAbandonedLobbies();

        // Still well within the grace period - get() should not throw.
        assertThat(lobbyService.get(host.lobby().getCode())).isNotNull();
    }
}
