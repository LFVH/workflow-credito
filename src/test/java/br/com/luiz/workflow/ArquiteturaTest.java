package br.com.luiz.workflow;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * O centro do hexagono (domain/ e application/) nao conhece framework nem adaptador.
 * Quem liga as pecas e o config/; quem fala com Spring, JPA e Kafka sao os adapters/.
 * Roda no "mvn verify" do CI: um import proibido derruba o build.
 */
@AnalyzeClasses(packages = "br.com.luiz.workflow", importOptions = ImportOption.DoNotIncludeTests.class)
class ArquiteturaTest {

    private static final String[] CENTRO = {"br.com.luiz.workflow.domain..", "br.com.luiz.workflow.application.."};

    @ArchTest
    static final ArchRule centroNaoDependeDoSpring = noClasses()
            .that().resideInAnyPackage(CENTRO)
            .should().dependOnClassesThat().resideInAPackage("org.springframework..")
            .because("domain/ e application/ sao Java puro; o Spring entra pelo config/ e pelos adapters/");

    @ArchTest
    static final ArchRule centroNaoDependeDoJakarta = noClasses()
            .that().resideInAnyPackage(CENTRO)
            .should().dependOnClassesThat().resideInAPackage("jakarta..")
            .because("anotacoes de JPA e validacao ficam nas entidades do adaptador de persistencia");

    @ArchTest
    static final ArchRule centroNaoDependeDosAdapters = noClasses()
            .that().resideInAnyPackage(CENTRO)
            .should().dependOnClassesThat().resideInAPackage("br.com.luiz.workflow.adapters..")
            .because("as dependencias apontam para dentro: adapters/ conhecem o centro, nunca o contrario");
}
