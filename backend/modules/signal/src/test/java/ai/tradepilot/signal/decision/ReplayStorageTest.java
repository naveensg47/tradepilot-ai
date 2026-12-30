package ai.tradepilot.signal.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import ai.tradepilot.analysis.judge.SetupReplay;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import tools.jackson.databind.json.JsonMapper;

class ReplayStorageTest {
  @Test
  void insertOnlyAndStorageFailureDoesNotEscape() {
    var jdbc = mock(NamedParameterJdbcTemplate.class);
    var repo = new JdbcDecisionRepository(jdbc, JsonMapper.builder().build());
    var replay = new SetupReplay("private synthetic payload");
    when(jdbc.update(anyString(), any(SqlParameterSource.class)))
        .thenThrow(new IllegalStateException("private"));
    repo.attachReplay(23, replay);
    var params = ArgumentCaptor.forClass(SqlParameterSource.class);
    verify(jdbc).update(startsWith("INSERT INTO ai_read_replay"), params.capture());
    assertThat(params.getValue().getValue("id")).isEqualTo(23L);
    assertThat(params.getValue().getValue("body")).isEqualTo(replay.envelope());
    assertThat(params.getValue().getValue("digest")).isEqualTo(replay.checksum());
    assertThat(replay.toString()).doesNotContain("payload");
  }
}
