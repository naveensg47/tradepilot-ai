package ai.tradepilot.common.strategy;

import ai.tradepilot.common.domain.TradingStyle;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * A strategy's own name, for example "Copper Falcon" (ADR-0139).
 *
 * <p>A search finds several strategies of the same kind, so "Breakout" alone does not say which one
 * traded. The name is worked out from the strategy's fingerprint: the same rules always get the
 * same name, strategies found long ago have one too, and nothing needs storing. The animal shows
 * the trade type: small and quick for scalps, medium for intraday, large and patient for swings.
 *
 * <p>There are 7,680 names per trade type, so two strategies can share one, but rarely. Every
 * screen also shows the market and the kind of strategy.
 *
 * <p><b>Never reorder, remove or add words:</b> that would rename every strategy.
 */
public final class StrategyNickname {

  private static final List<String> FIRST =
      List.of(
          """
          Amber Ancient Arctic Ashen Autumn Azure Bamboo Basalt Blazing Bold
          Brass Brave Breezy Bright Brisk Bronze Calm Canyon Cedar Chalk
          Cherry Chestnut Clay Clear Clever Cloudy Coastal Cobalt Copper Coral
          Cosmic Cotton Crimson Crystal Curious Dapper Daring Dawn Deep Desert
          Diamond Dusky Eager Early Earnest Ebony Electric Elegant Ember Emerald
          Evening Fair Feather Fern Fiery Flint Floral Forest Fresh Frosty
          Garnet Gentle Ginger Glacier Glad Gleaming Golden Graceful Grand Granite
          Harbor Hardy Hazel Hidden Highland Honest Honey Humble Icy Indigo
          Iron Island Ivory Jade Jasper Jolly Keen Kind Lasting Lavender
          Lemon Lilac Lively Lofty Loyal Lucid Lunar Maple Marble Meadow
          Mellow Merry Midnight Mighty Misty Modest Morning Mossy Mountain Neat
          Neon Nimble Noble Northern Ocean Olive Onyx Opal Orange Orchid
          Patient Pearl Pepper Pine Plain Plum Polar Polished Prairie Proud
          Quartz Quick Quiet Rainy Rapid River Rosy Royal Ruby Rustic
          Saffron Sandy Sapphire Scarlet Shady Shiny Silent Silver Sincere Smoky
          Snowy Solar Southern Spring Steady Steel Stone Stormy Summer Sunny
          """
              .strip()
              .split("\\s+"));

  private static final Map<TradingStyle, List<String>> SECOND =
      Map.of(
          TradingStyle.SCALP,
          List.of(
              """
              Ant Bee Beetle Bluebird Bunting Canary Chickadee Chipmunk
              Cricket Dove Dragonfly Falcon Finch Firefly Gecko Goldfinch
              Grasshopper Hamster Hare Hornet Hummingbird Jay Kestrel Kingfisher
              Lark Lizard Magpie Marten Merlin Minnow Mockingbird Moth
              Mouse Nightingale Oriole Quail Rabbit Robin Sandpiper Sparrow
              Squirrel Starling Swallow Swift Tern Thrush Wasp Wren
              """
                  .strip()
                  .split("\\s+")),
          TradingStyle.INTRADAY,
          List.of(
              """
              Antelope Badger Beaver Bobcat Caracal Cheetah Cobra Collie
              Cougar Coyote Crane Deer Dingo Dolphin Eagle Egret
              Fox Gazelle Goose Greyhound Hawk Heron Hound Husky
              Ibex Impala Jackal Jaguar Koala Lemur Leopard Lynx
              Mongoose Ocelot Osprey Otter Owl Panther Pelican Pony
              Puma Raccoon Raven Seal Stork Tapir Wolf Wolverine
              """
                  .strip()
                  .split("\\s+")),
          TradingStyle.SWING,
          List.of(
              """
              Albatross Alligator Anaconda Bear Bison Boar Buffalo Bull
              Camel Caribou Clydesdale Condor Crocodile Elephant Elk Gaur
              Giraffe Gorilla Grizzly Hippo Humpback Kodiak Komodo Lion
              Mammoth Manatee Manta Marlin Moose Mustang Narwhal Orca
              Orangutan Ostrich Ox Panda Python Reindeer Rhino Sailfish
              Stallion Sturgeon Swordfish Tiger Tortoise Walrus Whale Yak
              """
                  .strip()
                  .split("\\s+")));

  private StrategyNickname() {}

  /**
   * The name of a strategy or playbook.
   *
   * @param style its trade type
   * @param id its fingerprint from the search, for example {@code fab5eb8bf21e5786}
   * @return the name, or {@code null} without a fingerprint
   */
  public static String of(TradingStyle style, String id) {
    if (id == null || id.isBlank()) {
      return null;
    }
    List<String> animals = SECOND.get(style);
    int pick = (int) Long.remainderUnsigned(hash(id), (long) FIRST.size() * animals.size());
    return FIRST.get(pick / animals.size()) + " " + animals.get(pick % animals.size());
  }

  /**
   * The name of an adopted strategy. The parts of a playbook share the playbook's name, because the
   * playbook is what the trader picked.
   *
   * @param strategy the adoption
   * @return the name, or {@code null} when it has no fingerprint
   */
  public static String of(AdoptedStrategy strategy) {
    return of(
        strategy.style(),
        strategy.isPlaybookPart() ? strategy.playbookId() : strategy.candidateId());
  }

  /** FNV-1a over the text: small, spreads evenly and gives the same number on every machine. */
  private static long hash(String text) {
    long hash = 0xcbf29ce484222325L;
    for (byte b : text.getBytes(StandardCharsets.UTF_8)) {
      hash = (hash ^ (b & 0xff)) * 0x100000001b3L;
    }
    return hash ^ (hash >>> 32);
  }
}
