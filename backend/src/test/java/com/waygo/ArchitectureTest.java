package com.waygo;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.apache.ibatis.annotations.Mapper;
import org.junit.jupiter.api.Test;

class ArchitectureTest {
  @Test
  void chatAndRelationCannotCreateBusinessDependencyCycles() {
    noClasses()
        .that()
        .resideInAPackage("com.waygo.chat..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage("com.waygo.trip..")
        .check(CLASSES);
    noClasses()
        .that()
        .resideInAPackage("com.waygo.relation..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage("com.waygo.chat..", "com.waygo.trip..")
        .check(CLASSES);
  }

  private static final JavaClasses CLASSES =
      new ClassFileImporter()
          .withImportOption(new ImportOption.DoNotIncludeTests())
          .importPackages("com.waygo");

  @Test
  void implementationIsPrivateToEachModule() {
    for (String module :
        "identity trip relation chat contact operations events storage".split(" ")) {
      String root = "com.waygo." + module;
      noClasses()
          .that()
          .resideOutsideOfPackage(root + "..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(root + ".mapper..", root + ".entity..", root + ".service.impl..")
          .check(CLASSES);
    }
  }

  @Test
  void controllersUseServiceInterfaces() {
    noClasses()
        .that()
        .resideInAPackage("com.waygo..controller..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            "..service.impl..",
            "..mapper..",
            "..entity..",
            "java.sql..",
            "org.springframework.jdbc..")
        .check(CLASSES);
  }

  @Test
  void serviceImplementationsUseMappersForSql() {
    noClasses()
        .that()
        .resideInAPackage("com.waygo..service..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage("..controller..", "org.springframework.jdbc..", "org.apache.ibatis..")
        .check(CLASSES);
  }

  @Test
  void mappersAreAnnotatedInterfaces() {
    classes()
        .that()
        .resideInAPackage("com.waygo..mapper..")
        .should()
        .beInterfaces()
        .andShould()
        .beAnnotatedWith(Mapper.class)
        .check(CLASSES);
  }

  @Test
  void mappersDoNotDependOnHigherLayers() {
    noClasses()
        .that()
        .resideInAPackage("com.waygo..mapper..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage("..controller..", "..service..", "..dto..")
        .check(CLASSES);
  }
}
