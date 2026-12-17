package ai.tradepilot.api.signals;

import ai.tradepilot.risk.quality.SetupQualitySettings;
import ai.tradepilot.signal.ailed.AiLedSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The signal policy in effect (U11), read only. Nothing here can change a setting: the values are
 * the server's settings file, shown so the trader sees the real cadence and the real share a
 * standard setup gets.
 */
@RestController
@RequestMapping("/api/v1/signals")
public class SignalPolicyController {

  private static final Logger log = LoggerFactory.getLogger(SignalPolicyController.class);

  private final AiLedSettings aiReads;
  private final SetupQualitySettings setupQuality;

  /**
   * @param aiReads when the AI reads the market itself
   * @param setupQuality sizing by setup quality
   */
  public SignalPolicyController(AiLedSettings aiReads, SetupQualitySettings setupQuality) {
    this.aiReads = aiReads;
    this.setupQuality = setupQuality;
  }

  /**
   * The policy in effect.
   *
   * @return the AI read cadence and the setup quality sizing
   */
  @GetMapping("/policy")
  public SignalPolicyView policy() {
    log.debug("Signal policy read");
    return SignalPolicyView.of(aiReads, setupQuality);
  }
}
