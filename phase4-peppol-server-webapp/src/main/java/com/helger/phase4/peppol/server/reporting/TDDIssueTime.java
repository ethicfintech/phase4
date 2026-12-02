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

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.helger.annotation.concurrent.Immutable;
import com.helger.base.string.StringHelper;

/**
 * The issue date and time of an AE Tax Data Document. A TDD that is sent again
 * because it was not delivered, or not answered, must be the same document as
 * the first attempt: the ASP application remembers the issue time of the first
 * attempt and hands it back when it asks for the TDD to be sent again.
 */
@Immutable
public final class TDDIssueTime
{
  private TDDIssueTime ()
  {}

  /**
   * @return The current time in UTC with millisecond precision, for the first
   *         attempt of a TDD.
   */
  @NonNull
  public static OffsetDateTime now ()
  {
    return OffsetDateTime.now (ZoneOffset.UTC).truncatedTo (ChronoUnit.MILLIS);
  }

  /**
   * @param aIssued
   *        The issue time of a TDD.
   * @return The text form exchanged with the ASP application, e.g.
   *         <code>2026-12-02T09:01:04.912Z</code>
   */
  @NonNull
  public static String format (@NonNull final OffsetDateTime aIssued)
  {
    return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format (aIssued);
  }

  /**
   * @param sIssued
   *        The text form created by {@link #format(OffsetDateTime)}. May be
   *        <code>null</code> or empty.
   * @return <code>null</code> if nothing was provided.
   * @throws IllegalArgumentException
   *         if the text is not a date and time with an offset
   */
  @Nullable
  public static OffsetDateTime parse (@Nullable final String sIssued)
  {
    if (StringHelper.hasNoText (sIssued))
      return null;
    try
    {
      return OffsetDateTime.parse (sIssued.trim (), DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }
    catch (final RuntimeException ex)
    {
      throw new IllegalArgumentException ("The TDD issue time '" + sIssued + "' is not a date and time with an offset",
                                          ex);
    }
  }
}
