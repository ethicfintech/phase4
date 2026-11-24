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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import java.util.List;

import org.junit.Test;
import org.w3c.dom.Document;

import com.helger.io.resource.ClassPathResource;
import com.helger.phase4.peppol.server.validation.PintAERules;
import com.helger.xml.serialize.read.DOMReader;

/**
 * Checks the PINT AE 1.0.5 rules ({@link PintAERules}) this gateway validates
 * invoices and credit notes with.
 */
public final class PintAERulesTest
{
  private static final String DOCTYPE_BILLING = "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2::Invoice##urn:peppol:pint:billing-1@ae-1::2.1";

  private static List <String> _validate (final String sName)
  {
    final Document aDoc = DOMReader.readXMLDOM (new ClassPathResource ("external/ae-samples/" + sName));
    assertNotNull (sName + " could not be read", aDoc);
    return PeppolSender._validatePintAE (aDoc.getDocumentElement (), DOCTYPE_BILLING);
  }

  @Test
  public void testAllRuleSetsAreAvailable ()
  {
    assertEquals (4, PintAERules.createRegistry ().getAll ().size ());
  }

  @Test
  public void testValidDocuments ()
  {
    for (final String sName : new String [] { "pint-ae-invoice.xml", "pint-ae-creditnote.xml" })
    {
      final List <String> aErrors = _validate (sName);
      assertEquals (sName + " is not valid: " + aErrors, 0, aErrors.size ());
    }
  }

  /**
   * The valid invoice the Peppol testbed sent on 24 November 2026 in the case
   * "Invoice reception (wildcard exact match)". The rules 1.0.4 rejected it.
   */
  @Test
  public void testInvoiceOfTheTestbed ()
  {
    final List <String> aErrors = _validate ("testbed-invoice-1.0.5.xml");
    assertEquals ("The testbed invoice is not valid: " + aErrors, 0, aErrors.size ());
  }

  @Test
  public void testInvalidInvoice ()
  {
    assertFalse (_validate ("pint-ae-invoice-invalid.xml").isEmpty ());
  }
}
