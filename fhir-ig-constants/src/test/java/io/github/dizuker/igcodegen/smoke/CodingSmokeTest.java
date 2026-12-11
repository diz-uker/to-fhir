package io.github.dizuker.igcodegen.smoke;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.medizininformatikinitiative.kerndatensatz.onkologie.Onkologie;
import hl7.terminology.r4.Terminology;
import org.hl7.fhir.r4.model.Coding;
import org.junit.jupiter.api.Test;

class CodingSmokeTest {

  @Test
  void codingAccessorReturnsExpectedSystemCodeAndDisplay() {
    Coding coding = Onkologie.CodeSystems.MiiCsOnkoIntention.K.coding();
    assertEquals(
        "https://www.medizininformatik-initiative.de/fhir/ext/modul-onko/CodeSystem/mii-cs-onko-intention",
        coding.getSystem());
    assertEquals("K", coding.getCode());
    assertEquals("kurativ", coding.getDisplay());
  }

  @Test
  void terminologyCodingCarriesNoVersion() {
    Coding coding = Terminology.CodeSystems.IdentifierType.MR.coding();
    assertEquals("http://terminology.hl7.org/CodeSystem/v2-0203", coding.getSystem());
    assertEquals("MR", coding.getCode());
    assertEquals("Medical record number", coding.getDisplay());
    assertNull(coding.getVersion());
  }

  @Test
  void disambiguatedConstantsRoundTripTheirOriginalCode() {
    Coding pos = Onkologie.CodeSystems.MiiCsOnkoTnmUicc.I_POS.coding();
    Coding neg = Onkologie.CodeSystems.MiiCsOnkoTnmUicc.I_NEG.coding();
    assertEquals("i+", pos.getCode());
    assertEquals("i-", neg.getCode());
  }

  @Test
  void fromValueLooksUpConstantByCode() {
    assertEquals(
        Onkologie.CodeSystems.MiiCsOnkoIntention.K,
        Onkologie.CodeSystems.MiiCsOnkoIntention.fromValue("K").orElseThrow());
    assertEquals(
        Onkologie.CodeSystems.MiiCsOnkoTnmUicc.I_POS,
        Onkologie.CodeSystems.MiiCsOnkoTnmUicc.fromValue("i+").orElseThrow());
    assertEquals(
        Onkologie.CodeSystems.MiiCsOnkoTnmUicc.I_NEG,
        Onkologie.CodeSystems.MiiCsOnkoTnmUicc.fromValue("i-").orElseThrow());
  }

  @Test
  void fromValueReturnsEmptyForUnknownCode() {
    assertTrue(Onkologie.CodeSystems.MiiCsOnkoIntention.fromValue("not-a-real-code").isEmpty());
  }

  @Test
  void fromValueOrThrowLooksUpConstantByCode() {
    assertEquals(
        Onkologie.CodeSystems.MiiCsOnkoIntention.K,
        Onkologie.CodeSystems.MiiCsOnkoIntention.fromValueOrThrow("K"));
    assertEquals(
        Onkologie.CodeSystems.MiiCsOnkoTnmUicc.I_POS,
        Onkologie.CodeSystems.MiiCsOnkoTnmUicc.fromValueOrThrow("i+"));
  }

  @Test
  void fromValueOrThrowThrowsForUnknownCode() {
    assertThrows(
        IllegalArgumentException.class,
        () -> Onkologie.CodeSystems.MiiCsOnkoIntention.fromValueOrThrow("not-a-real-code"));
  }
}
