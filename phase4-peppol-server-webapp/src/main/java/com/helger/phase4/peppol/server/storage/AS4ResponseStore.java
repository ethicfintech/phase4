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
package com.helger.phase4.peppol.server.storage;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;

import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;

import com.helger.io.file.SimpleFileIO;
import com.helger.phase4.logging.Phase4LoggerFactory;
import com.helger.phase4.peppol.server.APConfig;
import com.helger.phase4.sender.IAS4RawResponseConsumer;

/**
 * Stores the HTTP response the receiving Access Point gave to a message this
 * gateway sent, next to the dump of the request (<code>.as4out</code>). Only
 * active when the message dump is switched on
 * (<code>phase4.incoming.dump=true</code>). The files are the evidence of a
 * transmission: what was sent and what the other side answered.
 * <p>
 * All files are written below <code>as4dump/yyyy/MM/dd</code> of the data
 * directory (<code>global.datapath</code>), like the message dumps.
 */
public final class AS4ResponseStore
{
  private static final Logger LOGGER = Phase4LoggerFactory.getLogger (AS4ResponseStore.class);

  private AS4ResponseStore ()
  {}

  /**
   * @param sWhat
   *        Short description for the log, e.g. "outbound TDD"
   * @return A consumer that writes status line, headers and body of the
   *         response to a <code>.as4resp</code> file. Never throws.
   */
  @NonNull
  public static IAS4RawResponseConsumer create (@NonNull final String sWhat)
  {
    return aResponseMsg -> {
      if (!APConfig.isIncomingDumpEnabled ())
        return;
      try
      {
        final String sMessageID = aResponseMsg.getMessageID ();
        final ByteArrayOutputStream aBAOS = new ByteArrayOutputStream ();
        final String sHead = "AS4 message ID: " +
                             sMessageID +
                             "\n" +
                             "Sent: " +
                             aResponseMsg.getSentDateTime () +
                             "\n" +
                             "Response status: " +
                             (aResponseMsg.hasResponseStatusLine () ? aResponseMsg.getResponseStatusLine ().toString ()
                                                                    : "none") +
                             "\n" +
                             "Response headers: " +
                             aResponseMsg.getResponseHeaders () +
                             "\n\n";
        aBAOS.write (sHead.getBytes (StandardCharsets.UTF_8));
        if (aResponseMsg.hasResponseContent ())
          aBAOS.write (aResponseMsg.getResponseContent ());

        final File aFile = StorageHelper.getStorageFile (sMessageID, 0, ".as4resp");
        if (SimpleFileIO.writeFile (aFile, aBAOS.toByteArray ()).isFailure ())
          LOGGER.error ("Failed to write the response to the " + sWhat + " to '" + aFile.getAbsolutePath () + "'");
        else
          LOGGER.info ("Wrote the response to the " + sWhat + " to '" + aFile.getAbsolutePath () + "'");
      }
      catch (final Exception ex)
      {
        // Evidence only: never let it break the transmission
        LOGGER.error ("Failed to store the response to the " + sWhat, ex);
      }
    };
  }

  /**
   * Stores a business document in clear text (a Tax Data Document or an MLS,
   * as it is before signing and encryption, or after decryption). Only active
   * when the message dump is switched on. Never throws.
   *
   * @param sKind
   *        What it is, e.g. "tdd-outbound", "mls-received"
   * @param sID
   *        SBDH instance identifier of the document
   * @param aBytes
   *        The XML
   */
  public static void storeDocument (@NonNull final String sKind, @NonNull final String sID, final byte [] aBytes)
  {
    if (!APConfig.isIncomingDumpEnabled () || aBytes == null)
      return;
    try
    {
      final File aFile = StorageHelper.getStorageFile (sID, 0, "." + sKind + "-" + sID + ".xml");
      if (SimpleFileIO.writeFile (aFile, aBytes).isFailure ())
        LOGGER.error ("Failed to write the " + sKind + " document to '" + aFile.getAbsolutePath () + "'");
      else
        LOGGER.info ("Wrote the " + sKind + " document to '" + aFile.getAbsolutePath () + "'");
    }
    catch (final Exception ex)
    {
      LOGGER.error ("Failed to store the " + sKind + " document", ex);
    }
  }
}
