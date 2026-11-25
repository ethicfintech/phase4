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
package com.helger.phase4.peppol.server;

import java.util.concurrent.atomic.AtomicBoolean;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import com.helger.annotation.CheckForSigned;
import com.helger.annotation.concurrent.Immutable;
import com.helger.config.fallback.IConfigWithFallback;
import com.helger.httpclient.HttpClientSettings;
import com.helger.httpclient.HttpClientSettingsConfig;
import com.helger.peppol.servicedomain.EPeppolNetwork;
import com.helger.phase4.config.AS4Configuration;
import com.helger.phase4.logging.Phase4LoggerFactory;

@Immutable
public final class APConfig
{
  private static final Logger LOGGER = Phase4LoggerFactory.getLogger (APConfig.class);

  private APConfig ()
  {}

  @NonNull
  public static IConfigWithFallback getConfig ()
  {
    return AS4Configuration.getConfig ();
  }

  @NonNull
  public static EPeppolNetwork getPeppolStage ()
  {
    final String sStageID = getConfig ().getAsString ("peppol.stage");
    final EPeppolNetwork ret = EPeppolNetwork.getFromIDOrNull (sStageID);
    if (ret == null)
      throw new IllegalStateException ("Failed to determine peppol stage from value '" + sStageID + "'");
    return ret;
  }

  @Nullable
  public static String getMyPeppolSeatID ()
  {
    return getConfig ().getAsString ("peppol.seatid");
  }

  @Nullable
  public static String getMySmpUrl ()
  {
    return getConfig ().getAsString ("smp.url");
  }

  @Nullable
  public static String getPhase4ApiRequiredToken ()
  {
    return getConfig ().getAsString ("phase4.api.requiredtoken");
  }

  @Nullable
  public static String getMyPeppolCountryCode ()
  {
    return getConfig ().getAsString ("peppol.owner.countrycode");
  }

  @Nullable
  public static String getMyPeppolReportingSenderID ()
  {
    return getConfig ().getAsString ("peppol.reporting.senderid");
  }

  @Nullable
  public static String getMyPeppolReportingReceiverID ()
  {
    return getConfig ().getAsString ("peppol.reporting.receiverid");
  }

  @Nullable
  public static String getWebhookUrl ()
  {
    return getConfig ().getAsString ("phase4.webhook.url");
  }

  @Nullable
  public static String getWebhookToken ()
  {
    return getConfig ().getAsString ("phase4.webhook.token");
  }

  /**
   * @return The URL the TDD sending result is posted to. Defaults to the
   *         invoice webhook URL plus <code>/tdd-result</code>.
   */
  @Nullable
  public static String getWebhookMlsResultUrl ()
  {
    final String sWebhookUrl = getWebhookUrl ();
    if (sWebhookUrl == null || sWebhookUrl.isBlank ())
      return null;
    final String sBase = sWebhookUrl.trim ();
    return (sBase.endsWith ("/") ? sBase.substring (0, sBase.length () - 1) : sBase) + "/mls-result";
  }

  /**
   * @return The URL the TDD sending result is posted to. Defaults to the
   *         invoice webhook URL plus <code>/tdd-result</code>.
   */
  @Nullable
  public static String getWebhookTddResultUrl ()
  {
    final String sExplicit = getConfig ().getAsString ("phase4.webhook.tdd.url");
    if (sExplicit != null && !sExplicit.isBlank ())
      return sExplicit.trim ();
    final String sWebhookUrl = getWebhookUrl ();
    if (sWebhookUrl == null || sWebhookUrl.isBlank ())
      return null;
    final String sBase = sWebhookUrl.trim ();
    return (sBase.endsWith ("/") ? sBase.substring (0, sBase.length () - 1) : sBase) + "/tdd-result";
  }

  @Nullable
  public static String getAETDDReceiver ()
  {
    // C5 = Tax Authority participant ID (scheme:value)
    // Testbed default: 0242:000006-testbed.3001
    return getConfig ().getAsString ("peppol.ae.tdd.receiver", "0242:000006-testbed.3001");
  }

  /**
   * @return <code>true</code> (default) to validate every AE Tax Data Document
   *         before it is sent. Can be switched off with
   *         <code>peppol.ae.tdd.validate=false</code> if the validation rules
   *         shipped with the TDD library are behind the rules of the tax
   *         authority.
   */
  public static boolean isAETDDValidationEnabled ()
  {
    return getConfig ().getAsBoolean ("peppol.ae.tdd.validate", true);
  }

  /**
   * @return <code>true</code> if a single request may ask the send API to skip
   *         the PINT AE check that runs before a document is sent
   *         (<code>peppol.ae.presend.validation.skip-allowed=true</code>).
   *         <code>false</code> (default): every document is checked and an
   *         invalid one is never sent. Only meant for the tax authority test
   *         cases in which an invalid invoice has to reach the receiving
   *         Access Point.
   */
  public static boolean isAEPreSendValidationSkipAllowed ()
  {
    return getConfig ().getAsBoolean ("peppol.ae.presend.validation.skip-allowed", false);
  }

  public static boolean isIncomingDumpEnabled ()
  {
    // Default false in production to avoid filling disk with bot traffic
    return getConfig ().getAsBoolean ("phase4.incoming.dump", false);
  }

  public static boolean isSchedulePeppolReporting ()
  {
    return getConfig ().getAsBoolean ("peppol.reporting.scheduled", true);
  }

  @CheckForSigned
  public static int getPeppolReportingScheduleDayOfMonth ()
  {
    return getConfig ().getAsInt ("peppol.reporting.schedule.day-of-month", 2);
  }

  @CheckForSigned
  public static int getPeppolReportingScheduleHour ()
  {
    return getConfig ().getAsInt ("peppol.reporting.schedule.hour", 1);
  }

  @CheckForSigned
  public static int getPeppolReportingScheduleMinute ()
  {
    return getConfig ().getAsInt ("peppol.reporting.schedule.minute", 0);
  }

  private static final AtomicBoolean PROXY_INITED = new AtomicBoolean (false);
  private static HttpClientSettingsConfig.HttpClientConfig s_aHCC = null;

  /**
   * Apply the configured outbound HTTP proxy settings to the provided {@link HttpClientSettings}.
   * This reads the <code>http.proxy.*</code> configuration properties and applies them to the
   * general proxy of the provided settings object.
   *
   * @param aHCS
   *        The HTTP client settings to configure. May not be <code>null</code>.
   */
  public static void applyHttpProxySettings (@NonNull final HttpClientSettings aHCS)
  {
    HttpClientSettingsConfig.HttpClientConfig aHCC = s_aHCC;
    if (PROXY_INITED.compareAndSet (false, true))
    {
      // No special configuration prefix needed
      s_aHCC = aHCC = HttpClientSettingsConfig.HttpClientConfig.create (getConfig (), "");
      if (aHCC != null && aHCC.getHttpProxyEnabled (false).isTrue ())
        LOGGER.info ("Using HTTP outbound proxy " + aHCC.getHttpProxyObject ());
    }
    if (aHCC != null)
      HttpClientSettingsConfig.assignConfigValuesForProxy (aHCS.getGeneralProxy (), aHCC);
  }
}
