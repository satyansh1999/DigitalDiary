package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Queue;

/** JVM tests for {@link LatestJob}: an older search never replaces a newer one. */
public class LatestJobTest {

  private final Queue<Runnable> mWorker = new ArrayDeque<>();
  private final Queue<Runnable> mMain = new ArrayDeque<>();
  private final List<String> mStarted = new ArrayList<>();
  private final List<String> mShown = new ArrayList<>();
  private final LatestJob<String> mJob = new LatestJob<>(mWorker::add, mMain::add);

  private void search(String text) {
    mJob.run(() -> {
      mStarted.add(text);
      return text;
    }, mShown::add);
  }

  @Test
  public void overtakenWorkIsNotStarted() {
    search("a");
    search("ab");
    mWorker.remove().run();
    mWorker.remove().run();
    mMain.remove().run();
    assertEquals(Collections.singletonList("ab"), mStarted);
    assertEquals(Collections.singletonList("ab"), mShown);
  }

  @Test
  public void resultThatArrivesLateIsDropped() {
    search("a");
    mWorker.remove().run(); // done, but not shown yet
    search("ab");
    mMain.remove().run();
    assertEquals(Collections.emptyList(), mShown);
    mWorker.remove().run();
    mMain.remove().run();
    assertEquals(Collections.singletonList("ab"), mShown);
  }

  @Test
  public void oneAfterTheOther() {
    for (String text : Arrays.asList("a", "b")) {
      search(text);
      mWorker.remove().run();
      mMain.remove().run();
    }
    assertEquals(Arrays.asList("a", "b"), mShown);
  }
}
