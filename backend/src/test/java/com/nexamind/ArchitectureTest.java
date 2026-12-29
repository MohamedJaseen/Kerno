package com.nexamind;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RestController;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ArchitectureTest {
    private final JavaClasses production = new ClassFileImporter()
        .withImportOption(new ImportOption.DoNotIncludeTests())
        .importPackages("com.nexamind");

    @Test
    void featureModulesHaveNoDependencyCycles() {
        slices().matching("com.nexamind.(*)..").should().beFreeOfCycles().check(production);
    }

    @Test
    void adaptersStayOutsideUseCasesAndHttpModels() {
        noClasses().that().resideInAPackage("..application..").should().dependOnClassesThat()
            .resideInAnyPackage("com.nexamind..infrastructure..", "com.nexamind..presentation..").check(production);
        noClasses().that().resideInAPackage("..presentation..").should().dependOnClassesThat()
            .areAnnotatedWith(jakarta.persistence.Entity.class).check(production);
        classes().that().areAnnotatedWith(RestController.class).should().resideInAPackage("..presentation..")
            .check(production);
    }

    @Test
    void domainRulesAreIndependentOfFrameworksAndAdapters() {
        classes().that().resideInAPackage("..domain..").should().onlyDependOnClassesThat()
            .resideInAnyPackage("java..", "com.nexamind..domain..", "com.nexamind.shared")
            .check(production);
    }

    @Test
    void applicationServicesDoNotDependOnTransportOrDatabaseClients() {
        noClasses().that().areAnnotatedWith(Service.class).should().dependOnClassesThat()
            .resideInAnyPackage("org.springframework.web..", "org.springframework.http..",
                "org.springframework.security..", "jakarta.servlet..", "jakarta.persistence..",
                "org.springframework.jdbc..", "java.sql..", "..presentation..", "..infrastructure..",
                "software.amazon.awssdk..", "com.rabbitmq..", "java.net.http..")
            .check(production);
        noClasses().that().areAnnotatedWith(Service.class).should().dependOnClassesThat()
            .areAnnotatedWith(org.springframework.stereotype.Repository.class).check(production);
    }

    @Test
    void servicesAndControllersReceiveTheirDependenciesAtConstruction() {
        com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields()
            .that().areDeclaredInClassesThat().areAnnotatedWith(Service.class)
            .or().areDeclaredInClassesThat().areAnnotatedWith(RestController.class)
            .should().beFinal().check(production);
    }

    @Test
    void repositoriesRemainPrivateAndControllersCannotBypassUseCases() {
        noClasses().that().resideInAnyPackage("..presentation..", "..application.port.in..")
            .should().dependOnClassesThat().resideInAnyPackage("..application.port.out..", "com.nexamind..infrastructure..")
            .check(production);
        noClasses().that().areAssignableTo(org.springframework.data.repository.Repository.class).should().bePublic().check(production);
        noClasses().that().areAnnotatedWith(RestController.class).should().dependOnClassesThat()
            .haveSimpleNameEndingWith("Repository").check(production);
    }
}
