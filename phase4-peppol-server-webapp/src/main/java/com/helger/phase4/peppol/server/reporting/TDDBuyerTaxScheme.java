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
package com.helger.phase4.peppol.server.reporting;

import org.jspecify.annotations.Nullable;

import com.helger.peppol.uae.tdd.v100.ReportedDocumentType;
import com.helger.peppol.uae.tdd.v100.ReportedTransactionType;
import com.helger.peppol.uae.tdd.v100.TaxDataType;

import oasis.names.specification.ubl.schema.xsd.commonaggregatecomponents_21.CustomerPartyType;
import oasis.names.specification.ubl.schema.xsd.commonaggregatecomponents_21.PartyTaxSchemeType;
import oasis.names.specification.ubl.schema.xsd.commonaggregatecomponents_21.PartyType;
import oasis.names.specification.ubl.schema.xsd.commonaggregatecomponents_21.TaxSchemeType;
import oasis.names.specification.ubl.schema.xsd.creditnote_21.CreditNoteType;
import oasis.names.specification.ubl.schema.xsd.invoice_21.InvoiceType;

/**
 * Adds the tax scheme code of the buyer tax identifier (ibt-048-1, e.g.
 * <code>VAT</code>) to the reported document of an AE Tax Data Document.<br>
 * The TDD builder of <code>peppol-uae-tdd</code> 1.0.0 copies the buyer tax
 * identifier but leaves <code>cac:TaxScheme</code> empty, so the code is copied
 * from the invoice here after building.
 */
public final class TDDBuyerTaxScheme
{
  private TDDBuyerTaxScheme ()
  {}

  @Nullable
  private static String _getSchemeID (@Nullable final PartyTaxSchemeType aPTS)
  {
    if (aPTS == null || aPTS.getTaxScheme () == null)
      return null;
    final String sID = aPTS.getTaxScheme ().getIDValue ();
    return sID == null || sID.isBlank () ? null : sID.trim ();
  }

  private static void _apply (@Nullable final TaxDataType aTDD, @Nullable final CustomerPartyType aSourceBuyer)
  {
    if (aTDD == null || aSourceBuyer == null || aSourceBuyer.getParty () == null)
      return;
    final PartyType aSourceParty = aSourceBuyer.getParty ();
    for (final ReportedTransactionType aRT : aTDD.getReportedTransaction ())
    {
      final ReportedDocumentType aRD = aRT.getReportedDocument ();
      if (aRD == null || aRD.getAccountingCustomerParty () == null || aRD.getAccountingCustomerParty ().getParty () == null)
        continue;
      for (final PartyTaxSchemeType aTDDPTS : aRD.getAccountingCustomerParty ().getParty ().getPartyTaxScheme ())
      {
        if (_getSchemeID (aTDDPTS) != null)
          continue;
        // The entry of the invoice with the same tax identifier
        final String sCompanyID = aTDDPTS.getCompanyIDValue ();
        String sSchemeID = null;
        for (final PartyTaxSchemeType aSrcPTS : aSourceParty.getPartyTaxScheme ())
          if (sCompanyID != null && sCompanyID.equals (aSrcPTS.getCompanyIDValue ()))
          {
            sSchemeID = _getSchemeID (aSrcPTS);
            break;
          }
        if (sSchemeID == null)
          continue;
        if (aTDDPTS.getTaxScheme () == null)
          aTDDPTS.setTaxScheme (new TaxSchemeType ());
        aTDDPTS.getTaxScheme ().setID (sSchemeID);
      }
    }
  }

  /**
   * Copy the buyer tax scheme code of the invoice into the TDD.
   *
   * @param aTDD
   *        The built TDD. May be <code>null</code>.
   * @param aInvoice
   *        The source invoice. May be <code>null</code>.
   */
  public static void applyFromInvoice (@Nullable final TaxDataType aTDD, @Nullable final InvoiceType aInvoice)
  {
    if (aInvoice != null)
      _apply (aTDD, aInvoice.getAccountingCustomerParty ());
  }

  /**
   * Copy the buyer tax scheme code of the credit note into the TDD.
   *
   * @param aTDD
   *        The built TDD. May be <code>null</code>.
   * @param aCreditNote
   *        The source credit note. May be <code>null</code>.
   */
  public static void applyFromCreditNote (@Nullable final TaxDataType aTDD, @Nullable final CreditNoteType aCreditNote)
  {
    if (aCreditNote != null)
      _apply (aTDD, aCreditNote.getAccountingCustomerParty ());
  }
}
