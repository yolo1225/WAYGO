package com.waygo;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class ArchitectureTest {
  @Test
  void persistenceIsPrivateToEachModule() {
    var classes =
        new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages("com.waygo");
    for (String module : "identity trip relation chat contact operations events".split(" ")) {
      String root = "com.waygo." + module;
      noClasses()
          .that()
          .resideOutsideOfPackage(root + "..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(root + ".infrastructure..", root + "..mapper..")
          .check(classes);
    }
    noClasses()
        .that()
        .resideInAnyPackage("..api..", "..domain..", "..platform..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage("..infrastructure..", "..mapper..")
        .check(classes);
  }
}
