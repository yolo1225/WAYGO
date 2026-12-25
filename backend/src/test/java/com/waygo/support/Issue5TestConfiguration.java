package com.waygo.support;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Explicitly imported only by Issue 5 tests and its test-classpath launcher. */
@TestConfiguration(proxyBeanMethods = false)
public class Issue5TestConfiguration {
  @Bean
  @Primary
  MutableClock issue5Clock() {
    return new MutableClock(Instant.now());
  }

  @Bean
  static BeanFactoryPostProcessor disableIssue5Scheduling() {
    return factory -> {
      var registry = (DefaultListableBeanFactory) factory;
      String name = "org.springframework.context.annotation.internalScheduledAnnotationProcessor";
      if (registry.containsBeanDefinition(name)) registry.removeBeanDefinition(name);
    };
  }

  public static final class MutableClock extends Clock {
    private final AtomicReference<Instant> now;
    private final ZoneId zone;

    public MutableClock(Instant initial) {
      this(new AtomicReference<>(initial), ZoneOffset.UTC);
    }

    private MutableClock(AtomicReference<Instant> now, ZoneId zone) {
      this.now = now;
      this.zone = zone;
    }

    public void advanceTo(Instant instant) {
      now.updateAndGet(
          previous -> {
            if (instant.isBefore(previous))
              throw new IllegalArgumentException("Test time must advance monotonically");
            return instant;
          });
    }

    @Override
    public ZoneId getZone() {
      return zone;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return new MutableClock(now, zone);
    }

    @Override
    public Instant instant() {
      return now.get();
    }
  }
}
