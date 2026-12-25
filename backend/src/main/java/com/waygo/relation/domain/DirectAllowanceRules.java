package com.waygo.relation.domain;

public final class DirectAllowanceRules {
  public static final int LIMIT = 5;

  private DirectAllowanceRules() {}

  public static Integer remaining(int used, boolean mutual) {
    return mutual ? null : Math.max(0, LIMIT - used);
  }

  public static boolean canConsume(int used, boolean mutual) {
    return mutual || used < LIMIT;
  }
}
