package io.github._16kush.iso20022.core.diff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.error.YAMLException;

class VolatilePathConfigTest {
    @TempDir
    Path tempDir;

    @Test
    void matchesExactLeafSuffixAndWildcardPatterns() {
        VolatilePathConfig config = VolatilePathConfig.of(List.of(
            "MsgId",
            "GrpHdr/CreDtTm",
            "/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/PmtId/InstrId",
            "CdtTrfTxInf[*]/PmtId/EndToEndId",
            "**/PmtInf[*]/ReqdExctnDt/Dt",
            "/Document/*/GrpHdr/NbOfTxs"
        ));

        assertThat(config.isVolatile("/Document/FIToFICstmrCdtTrf/GrpHdr/MsgId")).isTrue();
        assertThat(config.isVolatile("/Document/pain.001/GrpHdr[1]/MsgId[2]")).isTrue();
        assertThat(config.isVolatile("/Document/FIToFICstmrCdtTrf/GrpHdr/MyMsgId")).isFalse();

        assertThat(config.isVolatile("/Document/FIToFICstmrCdtTrf/GrpHdr/CreDtTm")).isTrue();
        assertThat(config.isVolatile("/Document/FIToFICstmrCdtTrf/GrpHdr[1]/CreDtTm")).isTrue();
        assertThat(config.isVolatile("/Document/FIToFICstmrCdtTrf/Other/CreDtTm")).isFalse();

        assertThat(config.isVolatile("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/PmtId/InstrId")).isTrue();
        assertThat(config.isVolatile("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[2]/PmtId/InstrId")).isFalse();

        assertThat(config.isVolatile("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/PmtId/EndToEndId")).isTrue();
        assertThat(config.isVolatile("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[12]/PmtId/EndToEndId")).isTrue();
        assertThat(config.isVolatile("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf/PmtId/EndToEndId")).isFalse();

        assertThat(config.isVolatile("/Document/CstmrCdtTrfInitn/PmtInf[1]/ReqdExctnDt/Dt")).isTrue();
        assertThat(config.isVolatile("PmtInf[3]/ReqdExctnDt/Dt")).isTrue();

        assertThat(config.isVolatile("/Document/FIToFICstmrCdtTrf/GrpHdr/NbOfTxs")).isTrue();
        assertThat(config.isVolatile("/Document/A/B/GrpHdr/NbOfTxs")).isFalse();
    }

    @Test
    void defaultsAndMergeContainExpectedPatterns() {
        VolatilePathConfig defaults = VolatilePathConfig.defaults();
        assertThat(defaults.patterns()).containsExactlyInAnyOrder("MsgId", "CreDtTm", "UETR", "EndToEndId");

        VolatilePathConfig merged = defaults.mergedWith(List.of("GrpHdr/CtrlSum"));
        assertThat(merged.isVolatile("/Document/FIToFICstmrCdtTrf/GrpHdr/MsgId")).isTrue();
        assertThat(merged.isVolatile("/Document/FIToFICstmrCdtTrf/GrpHdr/CtrlSum")).isTrue();
        assertThat(defaults.isVolatile("/Document/FIToFICstmrCdtTrf/GrpHdr/CtrlSum")).isFalse();
    }

    @Test
    void loadsValidYamlFromStringAndFile() throws IOException {
        String yaml = """
            volatilePaths:
              - MsgId
              - "**/CdtTrfTxInf[*]/PmtId/EndToEndId"
              - GrpHdr/CreDtTm
            """;
        VolatilePathConfig fromString = VolatilePathConfig.fromYaml(yaml);
        assertThat(fromString.patterns()).hasSize(3);
        assertThat(fromString.isVolatile("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[2]/PmtId/EndToEndId")).isTrue();

        Path yamlFile = tempDir.resolve("volatile.yml");
        Files.writeString(yamlFile, yaml);
        VolatilePathConfig fromFile = VolatilePathConfig.fromYaml(yamlFile);
        assertThat(fromFile.patterns()).isEqualTo(fromString.patterns());
    }

    @Test
    void rejectsUnsafeJavaObjectTagsAndInvalidYamlShapes() {
        assertThatThrownBy(() -> VolatilePathConfig.fromYaml("!!java.lang.ProcessBuilder [\"id\"]"))
            .isInstanceOf(YAMLException.class);

        assertThatThrownBy(() -> VolatilePathConfig.fromYaml("unknownKey:\n  - MsgId\n"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("unknownKey");

        assertThatThrownBy(() -> VolatilePathConfig.fromYaml("volatilePaths: MsgId\n"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("list");

        assertThatThrownBy(() -> VolatilePathConfig.fromYaml("volatilePaths:\n  - 123\n"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("string");

        assertThatThrownBy(() -> VolatilePathConfig.fromYaml("- MsgId\n"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("mapping");

        assertThat(VolatilePathConfig.fromYaml("   ").patterns()).isEmpty();
        assertThat(VolatilePathConfig.fromYaml("volatilePaths:\n").patterns()).isEmpty();
    }

    @Test
    void respectsExplicitIndexInSuffixPattern() {
        VolatilePathConfig config = VolatilePathConfig.of(List.of("CdtTrfTxInf[1]/PmtId/EndToEndId"));
        assertThat(config.isVolatile("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[1]/PmtId/EndToEndId")).isTrue();
        assertThat(config.isVolatile("/Document/FIToFICstmrCdtTrf/CdtTrfTxInf[2]/PmtId/EndToEndId")).isFalse();
    }
}
