package fr.lis.ikeyplus.rest;

import fr.lis.ikeyplus.IO.SDDSaxParser;
import fr.lis.ikeyplus.model.DataSet;
import fr.lis.ikeyplus.rest.InputParser.ValidatedSddUrlAndConfig;
import fr.lis.ikeyplus.services.IdentificationKeyGenerator;
import fr.lis.ikeyplus.utils.IkeyConfig;
import io.javalin.http.BadRequestResponse;
import io.javalin.http.Context;
import io.javalin.http.Handler;
import io.javalin.http.HttpResponseException;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.Map;
import java.util.Optional;

import static fr.lis.ikeyplus.IO.SingleAccessKeyTreeDumper.generateDotString;
import static fr.lis.ikeyplus.IO.SingleAccessKeyTreeDumper.generateFlatHtmlString;
import static fr.lis.ikeyplus.IO.SingleAccessKeyTreeDumper.generateFlatString;
import static fr.lis.ikeyplus.IO.SingleAccessKeyTreeDumper.generateFlatWikiString;
import static fr.lis.ikeyplus.IO.SingleAccessKeyTreeDumper.generateHtmlString;
import static fr.lis.ikeyplus.IO.SingleAccessKeyTreeDumper.generateInteractiveHtmlString;
import static fr.lis.ikeyplus.IO.SingleAccessKeyTreeDumper.generateSddString;
import static fr.lis.ikeyplus.IO.SingleAccessKeyTreeDumper.generateTreeString;
import static fr.lis.ikeyplus.IO.SingleAccessKeyTreeDumper.generateTreeWiki;
import static fr.lis.ikeyplus.rest.InputParser.Either.Left;
import static fr.lis.ikeyplus.rest.InputParser.Either.Right;
import static fr.lis.ikeyplus.utils.IkeyConfig.KeyRepresentation.FLAT;
import static fr.lis.ikeyplus.utils.IkeyConfig.KeyRepresentation.TREE;
import static fr.lis.ikeyplus.utils.IkeyConfig.OutputFormat.DOT;
import static fr.lis.ikeyplus.utils.IkeyConfig.OutputFormat.HTML;
import static fr.lis.ikeyplus.utils.IkeyConfig.OutputFormat.INTERACTIVE_HTML;
import static fr.lis.ikeyplus.utils.IkeyConfig.OutputFormat.PDF;
import static fr.lis.ikeyplus.utils.IkeyConfig.OutputFormat.SDD;
import static fr.lis.ikeyplus.utils.IkeyConfig.OutputFormat.TXT;
import static fr.lis.ikeyplus.utils.IkeyConfig.OutputFormat.WIKI;
import static fr.lis.ikeyplus.utils.IkeyConfig.OutputFormat.ZIP;
import static fr.lis.ikeyplus.utils.IkeyConfig.VerbosityLevel.HEADER;
import static fr.lis.ikeyplus.utils.IkeyConfig.VerbosityLevel.STATISTICS;
import static io.javalin.http.HttpStatus.NOT_IMPLEMENTED;

public class RestHandler implements Handler {
    private static final SDDSaxParser SDD_SAX_PARSER = new SDDSaxParser();
    private static final String CONTENT_TYPE_XML = "text/xml";
    private static final String CONTENT_TYPE_HTML = "text/html";
    private static final String CONTENT_TYPE_TXT = "text/plain";

    private final UrlFetcher urlFetcher;
    private final boolean allowPrivateAddresses;

    public RestHandler(final UrlFetcher urlFetcher, final boolean allowPrivateAddresses) {
        this.urlFetcher = urlFetcher;
        this.allowPrivateAddresses = allowPrivateAddresses;
    }

    @Override
    public void handle(final Context ctx) throws Exception {
        final InputParser inputParser = new InputParser(name -> Optional.ofNullable(ctx.queryParam(name)), allowPrivateAddresses);

        final var configOrErrors = inputParser.parseRequest();

        final ValidatedSddUrlAndConfig configAndUrl = switch (configOrErrors) {
            case Left<Map<String, String>, ?>(final Map<String, String> lValue) -> throw new BadRequestResponse("Invalid Input Parameters;", lValue);
            case Right<?, ValidatedSddUrlAndConfig> (final ValidatedSddUrlAndConfig rValue) -> rValue;
        };

        final URL validatedSddUrl = configAndUrl.sddUrl();
        try (final InputStream sddInputStream = fetch(validatedSddUrl)) {
            final var result = generateKey(sddInputStream, configAndUrl.config(), validatedSddUrl.toString());
            ctx.result(result.keyContent).contentType(result.contentType);
        }
    }

    private InputStream fetch(final URL url) throws IOException {
        try {
            return urlFetcher.getStream(url);
        } catch (final IllegalArgumentException e){
            final var message = e.getMessage() != null ? e.getMessage() : "retrieving url failed";
            throw new BadRequestResponse(message);
        }
    }

    record KeyGenerationResult(String keyContent, String contentType) {
    }

    static KeyGenerationResult generateKey(final InputStream sddInputStream,
                                           final IkeyConfig config,
                                           final String sddURL) throws Exception {
        // call identification key service
        final DataSet dataset = SDD_SAX_PARSER.parseDataset(sddInputStream, config);
        final IdentificationKeyGenerator identificationKeyGenerator =
            new IdentificationKeyGenerator(dataset, config);
        identificationKeyGenerator.createIdentificationKey();

        final var tree2dump = identificationKeyGenerator.getSingleAccessKeyTree();

        final String header = config.verbosity().contains(HEADER) ? generateHeader(config, sddURL, dataset.getLabel()) : "";
        final boolean showStatistics = config.verbosity().contains(STATISTICS);
        return switch (config.format()) {
            case TXT -> switch (config.representation()) {
                case TREE -> new KeyGenerationResult(generateTreeString(header, tree2dump), CONTENT_TYPE_TXT);
                case FLAT -> new KeyGenerationResult(generateFlatString(header, tree2dump), CONTENT_TYPE_TXT);
            };
            case WIKI -> switch (config.representation()) {
                case TREE -> new KeyGenerationResult(generateTreeWiki(tree2dump, showStatistics), CONTENT_TYPE_TXT);
                case FLAT -> new KeyGenerationResult(generateFlatWikiString(tree2dump), CONTENT_TYPE_TXT);
            };
            case HTML -> switch (config.representation()) {
                case TREE ->
                    new KeyGenerationResult(generateHtmlString(header, tree2dump, showStatistics), CONTENT_TYPE_HTML);
                case FLAT ->
                    new KeyGenerationResult(generateFlatHtmlString(header, tree2dump, showStatistics), CONTENT_TYPE_HTML);
            };
            case INTERACTIVE_HTML ->
                new KeyGenerationResult(generateInteractiveHtmlString(header, tree2dump, showStatistics), CONTENT_TYPE_HTML);
            case DOT -> new KeyGenerationResult(generateDotString(tree2dump), CONTENT_TYPE_TXT);
            case SDD -> new KeyGenerationResult(generateSddString(tree2dump), CONTENT_TYPE_XML);
            case PDF, ZIP ->
                throw new HttpResponseException(NOT_IMPLEMENTED.getCode(), "format not currently supported");
        };
    }

    private static String generateHeader(final IkeyConfig config, final String sddURL, final String label) {
        final String lineSeparator = System.lineSeparator();

        return "Generated by IKey+, Laboratoire Informatique et Systematique, UMR 7205, MNHN Paris" + lineSeparator +
            lineSeparator + label + lineSeparator +
            lineSeparator + "Options:" +
            lineSeparator + "sddURL=" + sddURL +
            lineSeparator + "format=" + config.format() +
            lineSeparator + "representation=" + config.representation() +
            lineSeparator + "fewStatesCharacterFirst=" + config.fewStatesCharacterFirst() +
            lineSeparator + "mergeCharacterStatesIfSameDiscrimination=" + config.mergeCharacterStatesIfSameDiscrimination() +
            lineSeparator + "pruning=" + config.pruningEnabled() +
            lineSeparator + "verbosity=" + config.verbosity() +
            lineSeparator + "scoreMethod=" + config.scoreMethod() +
            lineSeparator + "weightContext=" + config.weightContext() +
            lineSeparator + "weightType=" + config.weightType() +
            lineSeparator;
    }
}