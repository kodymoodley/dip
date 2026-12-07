package io.github.kodymoodley.dip.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import io.github.kodymoodley.dip.Closure;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import picocli.CommandLine.TypeConversionException;

class ClosureNamesTest {

  private final ClosureNames names = new ClosureNames();

  @ParameterizedTest
  @EnumSource(Closure.class)
  void eachOptionNameGivesItsClosure(Closure closure) {
    assertThat(names.convert(ClosureNames.optionName(closure))).isEqualTo(closure);
    assertThat(names.convert(ClosureNames.optionName(closure).toUpperCase(Locale.ROOT)))
        .isEqualTo(closure);
  }

  @Test
  void labelsUseSpacesWhereOptionNamesUseHyphens() {
    assertThat(ClosureNames.optionName(Closure.BASIC_RELEVANT)).isEqualTo("basic-relevant");
    assertThat(ClosureNames.label(Closure.BASIC_RELEVANT)).isEqualTo("basic relevant");
  }

  @Test
  void anUnknownNameIsRejected() {
    assertThatExceptionOfType(TypeConversionException.class)
        .isThrownBy(() -> names.convert("basic_relevant"))
        .withMessageContaining("expected preferential, rational");
  }

  @Test
  void withoutNamedClosuresAllAreChosen() {
    assertThat(ClosureNames.chosen(List.of(), EnumSet.allOf(Closure.class)))
        .containsExactly(Closure.values());
  }

  @Test
  void namedClosuresAreChosenOnceEachWeakestFirst() {
    assertThat(
            ClosureNames.chosen(
                List.of(Closure.LEXICOGRAPHIC, Closure.RATIONAL, Closure.LEXICOGRAPHIC),
                EnumSet.allOf(Closure.class)))
        .containsExactly(Closure.RATIONAL, Closure.LEXICOGRAPHIC);
  }
}
