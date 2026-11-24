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
package com.helger.phase4.peppol.server.validation;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.helger.diver.api.coord.DVRCoordinate;
import com.helger.io.resource.ClassPathResource;
import com.helger.phive.api.executorset.IValidationExecutorSetRegistry;
import com.helger.phive.api.executorset.ValidationExecutorSetRegistry;
import com.helger.phive.rules.api.PhiveRulesHelper;
import com.helger.phive.rules.api.PhiveRulesUBLHelper;
import com.helger.phive.xml.executorset.VesXmlBuilder;
import com.helger.phive.xml.source.IValidationSourceXML;
import com.helger.ubl21.UBL21Marshaller;
import com.helger.xml.namespace.MapBasedNamespaceContext;

/**
 * The PINT AE rules this gateway validates invoices and credit notes with, in
 * both directions: PINT AE 1.0.5 (OpenPeppol release 2026.11), mandatory in the
 * UAE from 3 December 2026.
 * <p>
 * The rule files are shipped with the application in
 * <code>external/pint-ae/2026.11</code>. They are taken unchanged from
 * phive-rules-peppol-pint 4.7.2 (github.com/phax/phive-rules, Apache License
 * 2.0). The release of the rules library this application can use (4.3.8) ends
 * with the rules 1.0.4 (2026.5), which reject documents that are valid under
 * 1.0.5.
 */
public final class PintAERules
{
  public static final String GROUP_ID = "org.peppol.pint.ae";
  public static final String VERSION = "2026.11";

  public static final DVRCoordinate VID_INVOICE = PhiveRulesHelper.createCoordinate (GROUP_ID, "invoice", VERSION);
  public static final DVRCoordinate VID_CREDIT_NOTE = PhiveRulesHelper.createCoordinate (GROUP_ID,
                                                                                         "creditnote",
                                                                                         VERSION);
  public static final DVRCoordinate VID_SB_INVOICE = PhiveRulesHelper.createCoordinate (GROUP_ID,
                                                                                        "invoice-self-billing",
                                                                                        VERSION);
  public static final DVRCoordinate VID_SB_CREDIT_NOTE = PhiveRulesHelper.createCoordinate (GROUP_ID,
                                                                                            "creditnote-self-billing",
                                                                                            VERSION);

  private static final String BASE_PATH = "external/pint-ae/" + VERSION + "/";
  private static final String FILE_PINT = "PINT-UBL-validation-preprocessed.xslt";
  private static final String FILE_ALIGNED = "PINT-jurisdiction-aligned-rules.xslt";

  private PintAERules ()
  {}

  private static void _register (@NonNull final IValidationExecutorSetRegistry <IValidationSourceXML> aRegistry,
                                 @NonNull final DVRCoordinate aVESID,
                                 @NonNull final String sDisplayName,
                                 final boolean bInvoice,
                                 @NonNull final String sDir)
  {
    final ClassLoader aCL = PintAERules.class.getClassLoader ();
    final MapBasedNamespaceContext aNSCtx = PhiveRulesUBLHelper.createUBL21NSContext (bInvoice ? UBL21Marshaller.invoice ()
                                                                                                                 .getRootElementNamespaceURI ()
                                                                                               : UBL21Marshaller.creditNote ()
                                                                                                                .getRootElementNamespaceURI ());
    VesXmlBuilder.builder ()
                 .vesID (aVESID)
                 .displayName (sDisplayName)
                 .addXSD (bInvoice ? UBL21Marshaller.getAllInvoiceXSDs () : UBL21Marshaller.getAllCreditNoteXSDs ())
                 .addSchematron (PhiveRulesHelper.createXSLT (new ClassPathResource (BASE_PATH + sDir + FILE_PINT, aCL),
                                                              aNSCtx))
                 .addSchematron (PhiveRulesHelper.createXSLT (new ClassPathResource (BASE_PATH + sDir + FILE_ALIGNED,
                                                                                     aCL), aNSCtx))
                 .registerInto (aRegistry);
  }

  /**
   * @return A new registry that contains the four PINT AE 1.0.5 rule sets
   *         (invoice and credit note, billing and self-billing).
   */
  @NonNull
  public static ValidationExecutorSetRegistry <IValidationSourceXML> createRegistry ()
  {
    final ValidationExecutorSetRegistry <IValidationSourceXML> aRegistry = new ValidationExecutorSetRegistry <> ();
    _register (aRegistry, VID_INVOICE, "Peppol PINT AE Invoice (UBL) 1.0.5", true, "billing/");
    _register (aRegistry, VID_CREDIT_NOTE, "Peppol PINT AE Credit Note (UBL) 1.0.5", false, "billing/");
    _register (aRegistry, VID_SB_INVOICE, "Peppol PINT AE Invoice Self-Billing (UBL) 1.0.5", true, "selfbilling/");
    _register (aRegistry,
               VID_SB_CREDIT_NOTE,
               "Peppol PINT AE Credit Note Self-Billing (UBL) 1.0.5",
               false,
               "selfbilling/");
    return aRegistry;
  }

  /**
   * @param sRootLocalName
   *        Local name of the root element of the business document
   * @param bIsSelfBilling
   *        <code>true</code> for a self-billing document
   * @return The rule set to use, or <code>null</code> if the document is
   *         neither an Invoice nor a CreditNote.
   */
  @Nullable
  public static DVRCoordinate getVESID (@Nullable final String sRootLocalName, final boolean bIsSelfBilling)
  {
    if ("Invoice".equals (sRootLocalName))
      return bIsSelfBilling ? VID_SB_INVOICE : VID_INVOICE;
    if ("CreditNote".equals (sRootLocalName))
      return bIsSelfBilling ? VID_SB_CREDIT_NOTE : VID_CREDIT_NOTE;
    return null;
  }
}
