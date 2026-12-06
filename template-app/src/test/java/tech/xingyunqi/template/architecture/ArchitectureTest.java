package tech.xingyunqi.template.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noCodeUnits;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.core.importer.Location;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.conditions.ArchConditions;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.annotation.security.PermitAll;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;
import org.springframework.data.repository.Repository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@AnalyzeClasses(
        packages = ArchitectureTest.ROOT,
        importOptions = {ImportOption.DoNotIncludeTests.class, ArchitectureTest.ExcludePlatform.class})
class ArchitectureTest {

    static final String ROOT = "tech.xingyunqi.template";
    static final String[] IDENTITY = {ROOT + ".auth..", ROOT + ".users..", ROOT + ".sessions..", ROOT + ".rbac.."};

    /** 平台模块由自身的测试约束。 */
    static final class ExcludePlatform implements ImportOption {
        @Override
        public boolean includes(Location location) {
            return !location.contains("/tech/xingyunqi/template/platform/");
        }
    }

    private static final DescribedPredicate<JavaMethod> HANDLER = DescribedPredicate.describe(
            "request handlers",
            method -> method.getOwner().isAnnotatedWith(RestController.class)
                    && method.isMetaAnnotatedWith(RequestMapping.class));

    @ArchTest
    static final ArchRule bannedLibraries = noClasses()
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                    "org.dromara..",
                    "cn.hutool..",
                    "cn.dev33..",
                    "com.baomidou..",
                    "org.mybatis..",
                    "org.apache.ibatis..");

    @ArchTest
    static final ArchRule noFieldInjection = NO_CLASSES_SHOULD_USE_FIELD_INJECTION.allowEmptyShould(true);

    @ArchTest
    static final ArchRule noStandardStreams = NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;

    @ArchTest
    static final ArchRule noValueInjection = noFields()
            .should()
            .beAnnotatedWith(Value.class)
            .as("配置只通过 @ConfigurationProperties 读取")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule noValueParameters = noCodeUnits()
            .should(ArchConditions.have(DescribedPredicate.describe(
                    "parameters annotated with @Value",
                    (JavaCodeUnit unit) -> unit.getParameters().stream()
                            .anyMatch(parameter -> parameter.isAnnotatedWith(Value.class)))))
            .as("配置只通过 @ConfigurationProperties 读取")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule noEnvironmentLookup = noClasses()
            .should()
            .callMethod(System.class, "getenv", String.class)
            .orShould()
            .callMethod(System.class, "getenv")
            .as("配置只通过 @ConfigurationProperties 读取");

    @ArchTest
    static final ArchRule noJakartaTransactional = noClasses()
            .should()
            .dependOnClassesThat()
            .haveFullyQualifiedName("jakarta.transaction.Transactional")
            .as("事务使用 Spring @Transactional");

    @ArchTest
    static final ArchRule webDoesNotUsePersistence = noClasses()
            .that()
            .resideInAPackage("..web..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("..persistence..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule servicesDoNotDependOnWeb = noClasses()
            .that()
            .resideOutsideOfPackages("..web..", ROOT + ".cli..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage(ROOT + "..web..")
            .orShould()
            .dependOnClassesThat()
            .resideInAnyPackage(
                    "jakarta.servlet..",
                    "org.springframework.web.bind..",
                    "org.springframework.web.context..",
                    "org.springframework.web.method..",
                    "org.springframework.web.multipart..",
                    "org.springframework.web.servlet..",
                    "org.springframework.http.server..")
            .as("service 不依赖 web 层；RestClient、UriComponentsBuilder 等客户端工具除外")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule modulesFreeOfCycles =
            slices().matching(ROOT + ".(*)..").should().beFreeOfCycles().allowEmptyShould(true);

    @ArchTest
    static final ArchRule nonIdentityModulesDoNotDependOnIdentity = noClasses()
            .that()
            .resideInAnyPackage(ROOT + ".files..", ROOT + ".audit..", ROOT + ".todos..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(IDENTITY)
            .as("文件、审计、todos 在验证角色下也提供，不依赖身份模块")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule entitiesDeclareTable = classes()
            .that()
            .resideInAPackage("..persistence..")
            .and(DescribedPredicate.describe(
                    "have an @Id field",
                    (JavaClass type) ->
                            type.getAllFields().stream().anyMatch(field -> field.isAnnotatedWith(Id.class))))
            .should(ArchConditions.have(DescribedPredicate.describe(
                    "@Table with an explicit name",
                    (JavaClass type) -> type.tryGetAnnotationOfType(Table.class)
                            .map(table ->
                                    !table.value().isBlank() || !table.name().isBlank())
                            .orElse(false))))
            .as("实体用 @Table 写明复数表名")
            .allowEmptyShould(true);

    private static final DescribedPredicate<JavaMethod> LOADS_AGGREGATE_WITH_COLLECTIONS = DescribedPredicate.describe(
            "repository methods returning aggregates with entity collections",
            method -> method.getOwner().isAssignableTo(Repository.class)
                    && method.getReturnType().getAllInvolvedRawTypes().stream()
                            .anyMatch(ArchitectureTest::hasEntityCollection));

    /** 事务外加载子集合会为同一线程申请第二个连接。 */
    @ArchTest
    static final ArchRule aggregateReadsRunInTransactions = methods()
            .that(LOADS_AGGREGATE_WITH_COLLECTIONS)
            .should(ArchConditions.have(DescribedPredicate.describe(
                    "@Transactional on the method or its repository",
                    method -> method.isAnnotatedWith(Transactional.class)
                            || method.getOwner().isAnnotatedWith(Transactional.class))));

    static boolean hasEntityCollection(JavaClass type) {
        return type.getAllFields().stream()
                .anyMatch(field -> field.isAnnotatedWith(MappedCollection.class)
                        || ((field.getRawType().isAssignableTo(Collection.class)
                                        || field.getRawType().isAssignableTo(Map.class))
                                && field.getType().getAllInvolvedRawTypes().stream()
                                        .anyMatch(element -> element.isAnnotatedWith(Table.class))));
    }

    @ArchTest
    static final ArchRule handlersDeclareAuthorization = methods()
            .that(HANDLER)
            .should()
            .beAnnotatedWith(PermitAll.class)
            .orShould()
            .beAnnotatedWith(PreAuthorize.class)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule handlersDeclareOperationId = methods()
            .that(HANDLER)
            .should(ArchConditions.have(DescribedPredicate.describe(
                    "@Operation with operationId, or hidden",
                    (JavaMethod method) -> method.isAnnotatedWith(Hidden.class)
                            || method.getOwner().isAnnotatedWith(Hidden.class)
                            || method.tryGetAnnotationOfType(Operation.class)
                                    .map(operation -> !operation.operationId().isBlank() || operation.hidden())
                                    .orElse(false))))
            .allowEmptyShould(true);

    @Test
    void operationIdsAreUnique() {
        JavaClasses classes = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .withImportOption(new ExcludePlatform())
                .importPackages(ROOT);
        List<String> ids = new ArrayList<>();
        for (JavaClass type : classes) {
            for (JavaMethod method : type.getMethods()) {
                if (HANDLER.test(method)) {
                    method.tryGetAnnotationOfType(Operation.class)
                            .filter(operation -> !operation.operationId().isBlank())
                            .ifPresent(operation -> ids.add(operation.operationId()));
                }
            }
        }
        assertThat(ids).doesNotHaveDuplicates();
    }
}
