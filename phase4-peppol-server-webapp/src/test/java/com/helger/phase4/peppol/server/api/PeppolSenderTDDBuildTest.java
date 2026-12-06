/*
 * Copyright (C) 2020-2026 Philip Helger (www.helger.com)
 * philip[at]helger[dot]com
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.helger.phase4.peppol.server.api;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;
import org.w3c.dom.Document;

import com.helger.peppol.uae.tdd.codelist.EUAETDDDocumentTypeCode;
import com.helger.phase4.peppol.server.reporting.TDDIssueTime;
import com.helger.phase4.peppol.server.reporting.TDDReporter;
import com.helger.phase4.peppol.server.reporting.TDDValidation;
import com.helger.xml.serialize.read.DOMReader;

/**
 * The AE Tax Data Document built for a sent invoice or credit note must pass
 * the validation that runs before it is sent, for every type the sender uses:
 * Submit, Resubmit and Withdraw.
 */
public final class PeppolSenderTDDBuildTest
{
  private static final String TRANSPORT_ID = "6f386b28-f4a3-4d74-bfbb-31668bd153b7";

  private static Document _read (final String sName) throws Exception
  {
    try (final InputStream aIS = PeppolSenderTDDBuildTest.class.getResourceAsStream ("/external/ae-samples/" + sName))
    {
      assertNotNull ("Test file " + sName + " not found", aIS);
      final Document aDoc = DOMReader.readXMLDOM (aIS);
      assertNotNull (aDoc);
      return aDoc;
    }
  }

  private static void _buildAndValidate (final String sName, final EUAETDDDocumentTypeCode eType) throws Exception
  {
    final byte [] aTDD = PeppolSender.buildOutboundTDD (_read (sName), TRANSPORT_ID, eType);
    assertNotNull (aTDD);
    final String sTDD = new String (aTDD, StandardCharsets.UTF_8);

    // The type code and the reference to the invoice transmission are in the document
    assertTrue (sName + "/" + eType + ": type code missing in\n" + sTDD,
                sTDD.contains (">" + eType.getID () + "</"));
    assertTrue (sName + "/" + eType + ": transport header ID missing", sTDD.contains (TRANSPORT_ID));

    final List <String> aErrors = TDDValidation.getErrors (aTDD);
    assertEquals (sName + "/" + eType + " is not valid: " + aErrors + "\n" + sTDD, 0, aErrors.size ());
  }

  @Test
  public void testInvoice () throws Exception
  {
    for (final EUAETDDDocumentTypeCode eType : new EUAETDDDocumentTypeCode [] { EUAETDDDocumentTypeCode.SUBMIT,
                                                                                EUAETDDDocumentTypeCode.RESUBMIT,
                                                                                EUAETDDDocumentTypeCode.WITHDRAW })
      _buildAndValidate ("pint-ae-invoice.xml", eType);
  }

  @Test
  public void testCreditNote () throws Exception
  {
    for (final EUAETDDDocumentTypeCode eType : new EUAETDDDocumentTypeCode [] { EUAETDDDocumentTypeCode.SUBMIT,
                                                                                EUAETDDDocumentTypeCode.RESUBMIT,
                                                                                EUAETDDDocumentTypeCode.WITHDRAW })
      _buildAndValidate ("pint-ae-creditnote.xml", eType);
  }

  @Test
  public void testSameIssueTimeGivesTheSameDocument () throws Exception
  {
    // A TDD that is sent again must be the document of the first attempt
    final OffsetDateTime aIssued = TDDIssueTime.parse ("2026-12-02T09:01:04.912Z");
    for (final String sName : new String [] { "pint-ae-invoice.xml", "pint-ae-creditnote.xml" })
    {
      final byte [] aFirst = PeppolSender.buildOutboundTDD (_read (sName),
                                                            TRANSPORT_ID,
                                                            EUAETDDDocumentTypeCode.SUBMIT,
                                                            aIssued);
      Thread.sleep (5);
      final byte [] aAgain = PeppolSender.buildOutboundTDD (_read (sName),
                                                            TRANSPORT_ID,
                                                            EUAETDDDocumentTypeCode.SUBMIT,
                                                            TDDIssueTime.parse (TDDIssueTime.format (aIssued)));
      assertArrayEquals (sName + ": the second build differs from the first", aFirst, aAgain);
      final String sTDD = new String (aFirst, StandardCharsets.UTF_8);
      assertTrue (sName + ": issue date missing in\n" + sTDD, sTDD.contains (">2026-12-02</"));
      assertTrue (sName + ": issue time missing in\n" + sTDD, sTDD.contains (">09:01:04.912Z</"));
      assertEquals (sName + " is not valid", 0, TDDValidation.getErrors (aFirst).size ());
    }
  }

  private static String _reportingParty (final String sTDD)
  {
    final Matcher aMatcher = Pattern.compile ("ReportingParty>\\s*<[^>]*EndpointID schemeID=\"([^\"]+)\">([^<]+)<")
                                    .matcher (sTDD);
    assertTrue ("No reporting party in\n" + sTDD, aMatcher.find ());
    return aMatcher.group (1) + ":" + aMatcher.group (2);
  }

  @Test
  public void testReportingPartyIsTheSenderOfTheDocument () throws Exception
  {
    // The report is made for the business that sent the invoice (the seller), not for the Access Point
    for (final String sName : new String [] { "pint-ae-invoice.xml", "pint-ae-creditnote.xml" })
    {
      final String sTDD = new String (PeppolSender.buildOutboundTDD (_read (sName),
                                                                     TRANSPORT_ID,
                                                                     EUAETDDDocumentTypeCode.SUBMIT),
                                      StandardCharsets.UTF_8);
      assertTrue (sName + ": reporter role 01 missing", sTDD.contains (">01</"));
      assertEquals (sName, "0235:1236349812", _reportingParty (sTDD));
    }

    // The participant of the transmission has priority over the content of the document
    final byte [] aTDD = PeppolSender.buildOutboundTDD (_read ("pint-ae-invoice.xml"),
                                                        TRANSPORT_ID,
                                                        EUAETDDDocumentTypeCode.SUBMIT,
                                                        null,
                                                        TDDReporter.parse ("0235:1234567890"));
    assertEquals ("0235:1234567890", _reportingParty (new String (aTDD, StandardCharsets.UTF_8)));
    assertEquals (0, TDDValidation.getErrors (aTDD).size ());
  }

  @Test
  public void testReportingPartyOfASelfBilledDocument () throws Exception
  {
    final Document aDoc = _read ("pint-ae-invoice.xml");
    assertEquals ("iso6523-actorid-upis::0235:1236349812",
                  TDDReporter.getFromDocument (aDoc.getDocumentElement (), true).getURIEncoded ());
    assertEquals ("iso6523-actorid-upis::0235:1234560002",
                  TDDReporter.getFromDocument (aDoc.getDocumentElement (), false).getURIEncoded ());
    // A self-billed invoice is sent by the buyer and received by the seller
    aDoc.getDocumentElement ()
        .getElementsByTagNameNS ("urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2", "CustomizationID")
        .item (0)
        .setTextContent ("urn:peppol:pint:selfbilling-1@ae-1");
    assertEquals ("iso6523-actorid-upis::0235:1234560002",
                  TDDReporter.getFromDocument (aDoc.getDocumentElement (), true).getURIEncoded ());
    assertEquals ("iso6523-actorid-upis::0235:1236349812",
                  TDDReporter.getFromDocument (aDoc.getDocumentElement (), false).getURIEncoded ());
  }

  @Test
  public void testBuyerTaxSchemeCodeIsReported () throws Exception
  {
    // ibt-048-1: the buyer tax identifier is reported together with its tax scheme code
    for (final String sName : new String [] { "pint-ae-invoice.xml", "pint-ae-creditnote.xml" })
    {
      final String sTDD = new String (PeppolSender.buildOutboundTDD (_read (sName),
                                                                     TRANSPORT_ID,
                                                                     EUAETDDDocumentTypeCode.SUBMIT),
                                      StandardCharsets.UTF_8);
      final String sReported = sTDD.substring (sTDD.indexOf ("ReportedDocument>"), sTDD.indexOf ("SourceDocument>"));
      final String sBuyer = sReported.substring (sReported.indexOf ("AccountingCustomerParty>"));
      assertTrue (sName + ": buyer tax scheme code missing in\n" + sBuyer,
                  Pattern.compile ("TaxScheme>\\s*<[^>]*ID>VAT<").matcher (sBuyer).find ());
    }
  }

  @Test
  public void testInvalidTDDIsDetected ()
  {
    // Well-formed XML that is not a Tax Data Document at all
    final List <String> aErrors = TDDValidation.getErrors ("<TaxData xmlns=\"urn:peppol:schema:taxdata:1.0\"/>".getBytes (StandardCharsets.UTF_8));
    assertTrue ("An empty TaxData element must fail the validation", aErrors.size () > 0);
  }
}
