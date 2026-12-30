package ai.tradepilot.analysis.judge.claude;

import ai.tradepilot.analysis.judge.JudgeResult;
import ai.tradepilot.analysis.judge.SetupReplay;
import ai.tradepilot.analysis.judge.SetupRequest;
import com.anthropic.core.ObjectMappers;
import com.anthropic.models.beta.messages.StructuredMessageCreateParams;
import com.fasterxml.jackson.core.JsonProcessingException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Allowlist only inference inputs. No SDK clients, arbitrary headers or provider errors. */
final class ReplayEnvelope {
  private final Map<String, Object> fields = new LinkedHashMap<>();
  private final List<Map<String, String>> attempts = new ArrayList<>();

  /** Starts the capture with what identifies the read. */
  ReplayEnvelope(SetupRequest request) {
    fields.put("format", 1);
    fields.put("symbol", request.symbol());
    fields.put("timeframe", request.timeframe().code());
    fields.put("candle", request.candleOpenTime().toString());
    fields.put("promptVersion", SetupPromptBuilder.PROMPT_VERSION);
    fields.put("endpoint", "/v1/messages");
    fields.put("anthropicVersion", "2026-10-21");
    fields.put("attempts", attempts);
  }

  /** Adds one attempt, with the body exactly as the SDK writes it. */
  void add(
      String lane,
      StructuredMessageCreateParams<ClaudeVerdict> params,
      long started,
      String answered)
      throws JsonProcessingException {
    var raw = params.rawParams();
    String body = ObjectMappers.jsonMapper().writeValueAsString(raw._body());
    var entry = new LinkedHashMap<String, String>();
    entry.put("lane", lane);
    entry.put("started", Instant.ofEpochMilli(started).toString());
    if (answered != null) entry.put("responseModel", answered);
    entry.put("body", body);
    entry.put(
        "beta",
        String.join(",", raw.betas().orElseThrow().stream().map(b -> b.asString()).toList()));
    attempts.add(entry);
  }

  /** Closes the capture and notes whether the read gave a usable answer. */
  SetupReplay finish(JudgeResult result) throws JsonProcessingException {
    fields.put("judged", result instanceof JudgeResult.Judged);
    return new SetupReplay(ObjectMappers.jsonMapper().writeValueAsString(fields));
  }
}
