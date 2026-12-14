/**
 * Sleep mode (Phase 4, ADR-0020 section 4, ADR-0052): when the trader is asleep or away, the
 * autopilot keeps trading under safer limits and only unusual alerts reach the phone.
 *
 * <p>Started by a daily schedule (default 23:30-07:00 IST, off until the trader switches it on) or
 * a one-off "I'm away until". Starting is immediate; the end is fixed when sleep starts and can be
 * pushed later but never earlier, because ending it early is a loosening (ADR-0014: tighten now,
 * loosen later). This package only answers "asleep until when?"; the discipline engine applies the
 * safer limits and the notification module decides which alerts wait for the morning.
 */
package ai.tradepilot.risk.sleep;
