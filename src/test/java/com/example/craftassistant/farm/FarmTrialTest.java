package com.example.craftassistant.farm;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FarmTrialTest {
 @Test void trialCountsOnlyPickupDeltasAndExcludesPausedTime(){
  var trial=new FarmTrial();
  trial.tick(1,"WALK",Map.of("wheat",20),true);
  trial.tick(2,"CHEST",Map.of("wheat",40),false);
  trial.tick(3,"PICKUP",Map.of("wheat",44),true);
  trial.suspend();
  trial.tick(500_000_000_000L,"WALK",Map.of("wheat",60),true);
  assertEquals(Map.of("wheat",4),trial.picked);
  assertEquals(0,trial.seconds());
  trial.tick(900_000_000_000L,"WALK",Map.of("wheat",60),true);
  assertTrue(trial.finished());
  assertEquals(300,trial.seconds());
 }
}
