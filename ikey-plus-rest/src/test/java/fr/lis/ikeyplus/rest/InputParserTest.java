package fr.lis.ikeyplus.rest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

import static fr.lis.ikeyplus.utils.IkeyConfig.KeyRepresentation;
import static fr.lis.ikeyplus.utils.IkeyConfig.KeyRepresentation.FLAT;
import static fr.lis.ikeyplus.utils.IkeyConfig.KeyRepresentation.TREE;
import static fr.lis.ikeyplus.utils.IkeyConfig.OutputFormat;
import static fr.lis.ikeyplus.utils.IkeyConfig.OutputFormat.DOT;
import static fr.lis.ikeyplus.utils.IkeyConfig.OutputFormat.HTML;
import static fr.lis.ikeyplus.utils.IkeyConfig.OutputFormat.INTERACTIVE_HTML;
import static fr.lis.ikeyplus.utils.IkeyConfig.OutputFormat.PDF;
import static fr.lis.ikeyplus.utils.IkeyConfig.OutputFormat.SDD;
import static fr.lis.ikeyplus.utils.IkeyConfig.OutputFormat.TXT;
import static fr.lis.ikeyplus.utils.IkeyConfig.ScoreMethod;
import static fr.lis.ikeyplus.utils.IkeyConfig.ScoreMethod.JACCARD;
import static fr.lis.ikeyplus.utils.IkeyConfig.ScoreMethod.SOKAL_AND_MICHENER;
import static fr.lis.ikeyplus.utils.IkeyConfig.ScoreMethod.XPER;
import static fr.lis.ikeyplus.utils.IkeyConfig.VerbosityLevel.HEADER;
import static fr.lis.ikeyplus.utils.IkeyConfig.VerbosityLevel.WARNING;
import static fr.lis.ikeyplus.utils.IkeyConfig.WeightContext.NO_WEIGHT;
import static fr.lis.ikeyplus.utils.IkeyConfig.WeightType.GLOBAL;
import static org.assertj.core.api.Assertions.assertThat;

class InputParserTest {

    @Nested
    @DisplayName("getValidatedSddUrl")
    class GetValidatedSddUrlTests {

        @Test
        void should_validate_normal_http_url() {
            final var parser = new InputParser(n-> Optional.of("http://google.com"));
            final var result = parser.getValidatedSddUrl();
            assertThat(result.isRight()).isTrue();
            assertThat(result.getRight()).isNotNull();
        }

        @Test
        void should_validate_normal_https_url() {
            final var parser = new InputParser(i -> Optional.of("https://google.com"));
            final var result = parser.getValidatedSddUrl();
            assertThat(result.isRight()).isTrue();
            assertThat(result.getRight()).isNotNull();
        }

        @Test
        void should_not_validate_normal_ftp_url() {
            final var parser = new InputParser(i -> Optional.of("ftp://google.com"));

            final var result = parser.getValidatedSddUrl();
            assertThat(result.isLeft()).isTrue();
            assertThat(result.getLeft().message()).isEqualTo("sddUrl protocol should be http or https");
        }

        @Test
        void should_not_validate_localhost_url() {
            final var parser = new InputParser(i -> Optional.of("http://localhost:12345/mysdd.xml"));

            final var result = parser.getValidatedSddUrl();
            assertThat(result.isLeft()).isTrue();
            assertThat(result.getLeft().message()).isEqualTo("sddUrl cannot have a private host");
        }

        @Test
        void should_validate_localhost_url_if_allowed() {
            final var lenientParser = new InputParser(a -> Optional.of("http://localhost:12345/mysdd.xml"), true);

            final var result = lenientParser.getValidatedSddUrl();
            assertThat(result.isRight()).isTrue();
            assertThat(result.getRight()).isNotNull();
        }

        @Test
        void should_not_validate_null_url() {
            final var parser = new InputParser(i -> Optional.empty());

            final var result = parser.getValidatedSddUrl();
            assertThat(result.isLeft()).isTrue();
            assertThat(result.getLeft().message()).isEqualTo("sddUrl cannot be missing");
        }

        @Test
        void should_not_validate_malformed_url() {
            final var parser = new InputParser(i -> Optional.of("../etc"));

            final var result = parser.getValidatedSddUrl();
            assertThat(result.isLeft()).isTrue();
            assertThat(result.getLeft().message()).isEqualTo("sddUrl is malformed");
        }
    }

    private static Function<String, Optional<String>> paramProvider(final Map<String, String> queryString) {
        return n -> {
            if(n.equalsIgnoreCase("sddUrl")) return Optional.of("https://dummy.valid.xml");
            return Optional.ofNullable(queryString.get(n));
        };
    }

    @Nested
    @DisplayName("parseRequest")
    class ParseRequestTests {

        @Test
        void should_init_with_defaults() {

            final var result = new InputParser(paramProvider(Map.of())).parseRequest().getRight();
            assertThat(result.config().getFormat()).isSameAs(TXT);
            assertThat(result.config().getScoreMethod()).isSameAs(XPER);
            assertThat(result.config().getVerbosity()).isEmpty();
            assertThat(result.config().getRepresentation()).isSameAs(TREE);
            assertThat(result.config().getWeightType()).isSameAs(GLOBAL);
            assertThat(result.config().getWeightContext()).isSameAs(NO_WEIGHT);
            assertThat(result.config().isFewStatesCharacterFirst()).isFalse();
            assertThat(result.config().isPruningEnabled()).isFalse();
            assertThat(result.config().isMergeCharacterStatesIfSameDiscrimination()).isFalse();
        }

        @Test
        void should_reject_invalid_enablePruning() {
            final var parser = new InputParser(paramProvider(Map.of("enablePruning", "noop")));
            final var result = parser.parseRequest();

            assertThat(result.isLeft()).isTrue();
            final Map<String, String> left = result.getLeft();
            assertThat(left)
                .containsKey("enablePruning")
                .containsValue("expected 'true' or 'false', got 'noop'");
        }

        private static Stream<Arguments> pruningValidArgs() {
            return Stream.of(
                Arguments.of("true", true),
                Arguments.of("TRUE", true),
                Arguments.of("True", true),
                Arguments.of("false", false),
                Arguments.of("FALSE", false),
                Arguments.of("fAlse", false)
            );
        }

        @ParameterizedTest
        @MethodSource("pruningValidArgs")
        void should_accept_valid_enablePruning_ignoring_case(final String paramValue, final boolean expected) {
            final var parser = new InputParser(paramProvider(Map.of("enablePruning", paramValue)));
            assertThat(parser.parseRequest().getRight().config().isPruningEnabled()).isEqualTo(expected);
        }

        @Test
        void should_default_empty_enablePruning_to_false() {
            final var parser = new InputParser(paramProvider(Map.of("enablePruning", "")));
            assertThat(parser.parseRequest().getRight().config().isPruningEnabled()).isFalse();
        }

        @Test
        void should_reject_invalid_fewStatesCharacterFirst() {
            final var parser = new InputParser(paramProvider(Map.of("fewStatesCharacterFirst", "noop")));
            final var result = parser.parseRequest();

            assertThat(result.isLeft()).isTrue();
            assertThat(result.getLeft())
                .containsKey("fewStatesCharacterFirst")
                .containsValue("expected 'true' or 'false', got 'noop'");
        }

        private static Stream<Arguments> fewStatesCharacterFirstValidArgs() {
            return Stream.of(
                Arguments.of("true", true),
                Arguments.of("TRUE", true),
                Arguments.of("True", true),
                Arguments.of("false", false),
                Arguments.of("FALSE", false),
                Arguments.of("fAlse", false)
            );
        }

        @ParameterizedTest
        @MethodSource("fewStatesCharacterFirstValidArgs")
        void should_accept_valid_fewStatesCharacterFirst_ignoring_case(final String value, final boolean expected) {
            final var parser = new InputParser(paramProvider(Map.of("fewStatesCharacterFirst", value)));
            assertThat(parser.parseRequest().getRight().config().isFewStatesCharacterFirst()).isEqualTo(expected);
        }

        @Test
        void should_default_empty_fewStatesCharacterFirst_to_false() {
            final var parser = new InputParser(paramProvider(Map.of("fewStatesCharacterFirst", "")));
            assertThat(parser.parseRequest().getRight().config().isFewStatesCharacterFirst()).isFalse();
        }

        @Test
        void should_reject_invalid_format() {
            final var parser = new InputParser(paramProvider(Map.of("format", "noop")));
            final var result = parser.parseRequest();

            assertThat(result.isLeft()).isTrue();
            assertThat(result.getLeft())
                .containsKey("format")
                .containsValue("expected one of [txt, html, interactivehtml, pdf, sdd, wiki, dot, zip], got 'noop'");
        }

        private static Stream<Arguments> validFormatArguments() {
            return Stream.of(
                Arguments.of("pdf", PDF),
                Arguments.of("Sdd", SDD),
                Arguments.of("HTML", HTML),
                Arguments.of("interactivehtml", INTERACTIVE_HTML),
                Arguments.of("", TXT)
            );
        }

        @ParameterizedTest(name = "for query param value {0} -> should return {1}")
        @MethodSource("validFormatArguments")
        void should_accept_valid_format_ignoring_case(final String value, final OutputFormat expected) {
            final var parser = new InputParser(paramProvider(Map.of("format", value)));
            assertThat(parser.parseRequest().getRight().config().getFormat()).isSameAs(expected);
        }

        @Test
        void should_default_empty_format_to_txt() {
            final var parser = new InputParser(paramProvider(Map.of("format", "")));
            assertThat(parser.parseRequest().getRight().config().getFormat()).isSameAs(TXT);
        }

        @Test
        void should_reject_invalid_keyRepresentation() {
            final var parser = new InputParser(paramProvider(Map.of("keyRepresentation", "noop")));
            final var result = parser.parseRequest();

            assertThat(result.isLeft()).isTrue();
            assertThat(result.getLeft())
                .containsKey("keyRepresentation")
                .containsValue("expected one of [tree, flat], got 'noop'");
        }

        private static Stream<Arguments> validKeyRepresentationArguments() {
            return Stream.of(
                Arguments.of("flat", FLAT),
                Arguments.of("Flat", FLAT),
                Arguments.of("tree", TREE),
                Arguments.of("Tree", TREE),
                Arguments.of("", TREE)
            );
        }

        @ParameterizedTest(name = "for query param value {0} -> should return {1}")
        @MethodSource("validKeyRepresentationArguments")
        void should_accept_valid_keyRepresentation_ignoring_case(final String value, final KeyRepresentation expected) {
            final var parser = new InputParser(paramProvider(Map.of("keyRepresentation", value)));
            assertThat(parser.parseRequest().getRight().config().getRepresentation()).isSameAs(expected);
        }

        @Test
        void should_default_empty_keyRepresentation_to_tree() {
            final var parser = new InputParser(paramProvider(Map.of("keyRepresentation", "")));
            assertThat(parser.parseRequest().getRight().config().getRepresentation()).isSameAs(TREE);
        }

        @Test
        void should_reject_invalid_scoreMethod() {
            final var parser = new InputParser(paramProvider(Map.of("scoreMethod", "noop")));
            final var result = parser.parseRequest();

            assertThat(result.isLeft()).isTrue();
            assertThat(result.getLeft())
                .containsKey("scoreMethod")
                .containsValue("expected one of [xper, jaccard, sokalAndMichener], got 'noop'");
        }

        private static Stream<Arguments> validScoreMethodArguments() {
            return Stream.of(
                Arguments.of("xper", XPER),
                Arguments.of("Jaccard", JACCARD),
                Arguments.of("sokalAndMichener", SOKAL_AND_MICHENER),
                Arguments.of("", XPER)
            );
        }

        @ParameterizedTest(name = "for query param value {0} -> should return {1}")
        @MethodSource("validScoreMethodArguments")
        void should_accept_valid_scoreMethod_ignoring_case(final String value, final ScoreMethod expected) {
            final var parser = new InputParser(paramProvider(Map.of("scoreMethod", value)));
            assertThat(parser.parseRequest().getRight().config().getScoreMethod()).isSameAs(expected);
        }

        @Test
        void should_default_empty_scoreMethod_to_xper() {
            final var parser = new InputParser(paramProvider(Map.of("scoreMethod", "")));
            assertThat(parser.parseRequest().getRight().config().getScoreMethod()).isSameAs(XPER);
        }

        @Test
        void should_reject_invalid_verbosity() {
            final var parser = new InputParser(paramProvider(Map.of("verbosity", "hoxs")));
            final var result = parser.parseRequest();

            assertThat(result.isLeft()).isTrue();
            assertThat(result.getLeft())
                .containsKey("verbosity")
                .containsValue("invalid flag(s) [x] in 'hoxs', allowed flags are [h, o, w, s]");
        }

        @Test
        void should_init_with_all_params_set() {
            final var parser = new InputParser(paramProvider(Map.of(
                "format", "html",
                "keyRepresentation", "flat",
                "fewStatesCharacterFirst", "true",
                "mergeCharacterStatesIfSameDiscrimination", "true",
                "enablePruning", "true",
                "verbosity", "hw",
                "scoreMethod", "jaccard"
            )));
            final var result = parser.parseRequest().getRight();
            assertThat(result.config().getFormat()).isSameAs(HTML);
            assertThat(result.config().getRepresentation()).isSameAs(FLAT);
            assertThat(result.config().isFewStatesCharacterFirst()).isTrue();
            assertThat(result.config().isMergeCharacterStatesIfSameDiscrimination()).isTrue();
            assertThat(result.config().isPruningEnabled()).isTrue();
            assertThat(result.config().getVerbosity()).containsExactlyInAnyOrder(HEADER, WARNING);
            assertThat(result.config().getScoreMethod()).isSameAs(ScoreMethod.JACCARD);
        }

        @Test
        void should_return_multiple_errors_if_multiple_wrong_params() {
            final var parser = new InputParser(paramProvider(Map.of(
                "format", "noop",
                "keyRepresentation", "noop"
            )));

            final var result = parser.parseRequest();

            assertThat(result.isLeft()).isTrue();
            assertThat(result.getLeft())
                .containsAllEntriesOf(Map.of(
                    "format", "expected one of [txt, html, interactivehtml, pdf, sdd, wiki, dot, zip], got 'noop'",
                    "keyRepresentation", "expected one of [tree, flat], got 'noop'"
                ));
        }

        @Test
        void should_return_validated_sdd_url_alongside_config() {
            final Map<String, String> params = Map.of(
                "sddURL", "https://example.org/genetta.sdd.xml",
                "format", "dot"
            );
            final var parser = new InputParser(n -> Optional.ofNullable(params.get(n)));

            final var result = parser.parseRequest();

            assertThat(result.isRight()).isTrue();
            // hasToString rather than isEqualTo: URL.equals may trigger a DNS lookup
            assertThat(result.getRight().sddUrl()).hasToString("https://example.org/genetta.sdd.xml");
            assertThat(result.getRight().config().getFormat()).isSameAs(DOT);
        }

        @Test
        void should_report_sdd_url_error_together_with_other_param_errors() {
            final Map<String, String> params = Map.of(
                "sddURL", "../etc",
                "format", "noop"
            );
            final var parser = new InputParser(n -> Optional.ofNullable(params.get(n)));

            final var result = parser.parseRequest();

            assertThat(result.isLeft()).isTrue();
            assertThat(result.getLeft())
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                    "sddURL", "sddUrl is malformed",
                    "format", "expected one of [txt, html, interactivehtml, pdf, sdd, wiki, dot, zip], got 'noop'"
                ));
        }

        @Test
        void should_ignore_unknown_params() {
            final var parser = new InputParser(paramProvider(Map.of(
                "kurwa", "mac",
                "format", "dot"
            )));
            final var result = parser.parseRequest().getRight();
            assertThat(result.config().getFormat()).isSameAs(DOT);
            assertThat(result.config().getRepresentation()).isSameAs(TREE);
        }
    }
}