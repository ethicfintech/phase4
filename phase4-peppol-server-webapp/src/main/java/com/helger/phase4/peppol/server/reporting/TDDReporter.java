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

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import com.helger.peppolid.IParticipantIdentifier;
import com.helger.peppolid.factory.PeppolIdentifierFactory;
import com.helger.phase4.logging.Phase4LoggerFactory;

/**
 * Finds the reporting party of an AE Tax Data Document: the business the
 * report is made for.<br>
 * A TDD of the sender side (reporter role 01) is reported for the business
 * that sent the invoice, a TDD of the receiver side (reporter role 02) for the
 * business that received it. The Access Point itself is never the reporting
 * party; it is named as the reporter's representative.<br>
 * The same participant is used in <code>pxs:ReportingParty</code>, as the
 * sender of the business document header and as the original sender of the
 * AS4 message.
 */
public final class TDDReporter
{
  private static final Logger LOGGER = Phase4LoggerFactory.getLogger (TDDReporter.class);
  private static final String CAC_NS = "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2";
  private static final String CBC_NS = "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";

  private TDDReporter ()
  {}

  @Nullable
  private static Element _child (@Nullable final Element aParent,
                                 @NonNull final String sNamespaceURI,
                                 @NonNull final String sLocalName)
  {
    if (aParent != null)
      for (Node aChild = aParent.getFirstChild (); aChild != null; aChild = aChild.getNextSibling ())
        if (aChild.getNodeType () == Node.ELEMENT_NODE &&
            sNamespaceURI.equals (aChild.getNamespaceURI ()) &&
            sLocalName.equals (aChild.getLocalName ()))
          return (Element) aChild;
    return null;
  }

  /**
   * Parse a participant identifier given as text.
   *
   * @param sID
   *        e.g. <code>0235:1234567890</code> or
   *        <code>iso6523-actorid-upis::0235:1234567890</code>. May be
   *        <code>null</code>.
   * @return <code>null</code> if nothing was given
   * @throws IllegalArgumentException
   *         if the text is not a participant identifier
   */
  @Nullable
  public static IParticipantIdentifier parse (@Nullable final String sID)
  {
    if (sID == null || sID.isBlank ())
      return null;
    final String sTrimmed = sID.trim ();
    IParticipantIdentifier ret = PeppolIdentifierFactory.INSTANCE.parseParticipantIdentifier (sTrimmed);
    if (ret == null)
      ret = PeppolIdentifierFactory.INSTANCE.createParticipantIdentifierWithDefaultScheme (sTrimmed);
    if (ret == null)
      throw new IllegalArgumentException ("'" + sTrimmed + "' is not a participant identifier");
    return ret;
  }

  /**
   * Read the reporting party from the business document: the electronic
   * address (<code>cbc:EndpointID</code>) of the party that sent it (sender
   * side) or received it (receiver side). An invoice is sent by the seller, a
   * self-billed invoice by the buyer.
   *
   * @param aUBLElement
   *        The UBL Invoice or CreditNote root element
   * @param bSenderSide
   *        <code>true</code> for the TDD of the sender side (reporter role
   *        01), <code>false</code> for the receiver side (reporter role 02)
   * @return <code>null</code> if the document does not name that party
   */
  @Nullable
  public static IParticipantIdentifier getFromDocument (@NonNull final Element aUBLElement, final boolean bSenderSide)
  {
    final Element aCustomization = _child (aUBLElement, CBC_NS, "CustomizationID");
    final boolean bSelfBilling = aCustomization != null &&
                                 aCustomization.getTextContent () != null &&
                                 aCustomization.getTextContent ().contains ("selfbilling");
    // The sender is the seller, except in self-billing
    final boolean bSeller = bSenderSide != bSelfBilling;
    final Element aParty = _child (_child (aUBLElement,
                                           CAC_NS,
                                           bSeller ? "AccountingSupplierParty" : "AccountingCustomerParty"),
                                   CAC_NS,
                                   "Party");
    final Element aEndpoint = _child (aParty, CBC_NS, "EndpointID");
    if (aEndpoint == null)
      return null;
    final String sScheme = aEndpoint.getAttribute ("schemeID").trim ();
    final String sValue = aEndpoint.getTextContent () == null ? "" : aEndpoint.getTextContent ().trim ();
    if (sScheme.isEmpty () || sValue.isEmpty ())
      return null;
    return PeppolIdentifierFactory.INSTANCE.createParticipantIdentifierWithDefaultScheme (sScheme + ":" + sValue);
  }

  /**
   * Determine the reporting party of a TDD.
   *
   * @param aUBLElement
   *        The UBL Invoice or CreditNote root element
   * @param bSenderSide
   *        <code>true</code> for the TDD of the sender side (reporter role
   *        01), <code>false</code> for the receiver side (reporter role 02)
   * @param aTransmissionParty
   *        The participant that sent (sender side) or received (receiver
   *        side) the document on the network, if known. It has priority over
   *        the content of the document. May be <code>null</code>.
   * @return Never <code>null</code>
   * @throws IllegalStateException
   *         if the reporting party cannot be determined
   */
  @NonNull
  public static IParticipantIdentifier resolve (@NonNull final Element aUBLElement,
                                                final boolean bSenderSide,
                                                @Nullable final IParticipantIdentifier aTransmissionParty)
  {
    final IParticipantIdentifier aFromDoc = getFromDocument (aUBLElement, bSenderSide);
    if (aTransmissionParty != null)
    {
      if (aFromDoc != null && !aFromDoc.getURIEncoded ().equalsIgnoreCase (aTransmissionParty.getURIEncoded ()))
        LOGGER.warn ("AE TDD: the " +
                     (bSenderSide ? "sender" : "receiver") +
                     " of the transmission is " +
                     aTransmissionParty.getURIEncoded () +
                     " but the document names " +
                     aFromDoc.getURIEncoded () +
                     " - reporting for the participant of the transmission");
      return aTransmissionParty;
    }
    if (aFromDoc == null)
      throw new IllegalStateException ("Cannot determine the reporting party of the AE TDD: the document has no " +
                                       (bSenderSide ? "sender" : "receiver") +
                                       " electronic address (cbc:EndpointID)");
    return aFromDoc;
  }
}
