package com.example.craftassistant.farm;

import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class FarmReportTest {
 @Test void tracksObservedPickupsWithoutCountingChestWithdrawalsOrPausedTime() {
  var report = new FarmReport();
  report.tick(0, "berry", Map.of("sweet_berries", 10), true);
  report.tick(1_000_000_000L, "berry", Map.of("sweet_berries", 17), true);
  report.tick(2_000_000_000L, null, Map.of("sweet_berries", 30), false);
  report.tick(3_000_000_000L, "berry", Map.of("sweet_berries", 26), true);
  report.suspend();
  report.tick(99_000_000_000L, "carrot", Map.of("carrot", 40), true);
  report.tick(100_000_000_000L, "carrot", Map.of("carrot", 43), true);
  assertEquals(Map.of("sweet_berries", 7, "carrot", 3), report.picked);
  assertEquals(4, report.seconds());
  assertEquals(Map.of("berry", 2_000_000_000L, "carrot", 1_000_000_000L), report.timeByCrop);
 }
}
