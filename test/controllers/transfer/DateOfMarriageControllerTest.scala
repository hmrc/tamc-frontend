/*
 * Copyright 2025 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package controllers.transfer

import config.ApplicationConfig
import controllers.actions.AuthRetrievals
import controllers.auth.PertaxAuthAction
import helpers.FakePertaxAuthAction
import models.*
import org.mockito.ArgumentMatchers
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.*
import play.api.Application
import play.api.i18n.MessagesApi
import play.api.inject.bind
import play.api.inject.guice.GuiceApplicationBuilder
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import services.CacheService.CACHE_MARRIAGE_DATE
import services.{CachingService, TimeService, TransferService}
import uk.gov.hmrc.time
import utils.{ControllerBaseTest, EmailAddress, MockAuthenticatedAction}

import java.time.{Clock, Instant, LocalDate}
import scala.concurrent.Future
import scala.reflect.ClassTag

class DateOfMarriageControllerTest extends ControllerBaseTest {

  val currentTaxYear: Int                    = time.TaxYear.current.startYear
  val mockTransferService: TransferService   = mock[TransferService]
  val mockCachingService: CachingService     = mock[CachingService]
  val mockTimeService: TimeService           = mock[TimeService]
  val mockClock: Clock                       = mock[Clock]
  val notificationRecord: NotificationRecord = NotificationRecord(EmailAddress("test@test.com"))
  val applicationConfig: ApplicationConfig   = instanceOf[ApplicationConfig]

  override def fakeApplication(): Application = GuiceApplicationBuilder()
    .overrides(
      bind[TransferService].toInstance(mockTransferService),
      bind[CachingService].toInstance(mockCachingService),
      bind[TimeService].toInstance(mockTimeService),
      bind[Clock].toInstance(mockClock),
      bind[AuthRetrievals].to[MockAuthenticatedAction],
      bind[MessagesApi].toInstance(stubMessagesApi()),
      bind[PertaxAuthAction].to[FakePertaxAuthAction]
    )
    .build()

  def controller: DateOfMarriageController =
    app.injector.instanceOf[DateOfMarriageController]

  override def beforeEach(): Unit = {
    super.beforeEach()
    reset(mockClock)
    when(mockClock.instant()).thenReturn(Instant.now())
    when(mockClock.getZone).thenReturn(time.TaxYear.ukTime)
  }

  when(mockTimeService.getCurrentDate) `thenReturn` LocalDate.now()
  when(mockTimeService.getCurrentTaxYear) `thenReturn` currentTaxYear

  "dateOfMarriage" should {
    "return success when no data in the cache" in {
      when(mockCachingService.get[DateOfMarriageFormInput](ArgumentMatchers.eq(CACHE_MARRIAGE_DATE))(any()))
        .thenReturn(Future.successful(None))

      val result = controller.dateOfMarriage()(request)
      status(result) shouldBe OK
    }

    "return success when data in the cache" in {
      val savedFormInput = DateOfMarriageFormInput(LocalDate.of(2018, 6, 1))
      when(mockCachingService.get[DateOfMarriageFormInput](ArgumentMatchers.eq(CACHE_MARRIAGE_DATE))(any()))
        .thenReturn(Future.successful(Some(savedFormInput)))

      val result = controller.dateOfMarriage()(request)
      status(result) shouldBe OK
    }
  }

  "dateOfMarriageAction" should {
    "return bad request" when {
      "an invalid form is submitted" in {
        val result = controller.dateOfMarriageAction()(request)
        status(result) shouldBe BAD_REQUEST
      }
    }

    "redirect the user" when {
      "a valid form is submitted" in {
        val dateOfMarriageInput = DateOfMarriageFormInput(LocalDate.now().minusYears(2))
        val request             = FakeRequest()
          .withMethod("POST")
          .withFormUrlEncodedBody(
            "dateOfMarriage.year"  -> dateOfMarriageInput.dateOfMarriage.getYear.toString,
            "dateOfMarriage.month" -> s"0${dateOfMarriageInput.dateOfMarriage.getMonthValue.toString}",
            "dateOfMarriage.day"   -> dateOfMarriageInput.dateOfMarriage.getDayOfMonth.toString
          )

        when(
          mockCachingService.put[DateOfMarriageFormInput](
            ArgumentMatchers.eq(CACHE_MARRIAGE_DATE),
            ArgumentMatchers.eq(dateOfMarriageInput)
          )(any(), any())
        )
          .thenReturn(Future.successful(dateOfMarriageInput))

        val result = controller.dateOfMarriageAction()(request)
        status(result)           shouldBe SEE_OTHER
        redirectLocation(result) shouldBe Some(controllers.transfer.routes.ChooseYearsController.chooseYears().url)
      }

      "the dateOfMarriage is 6 April and it is just after midnight UK time that day" in {
        when(mockClock.instant()).thenReturn(Instant.parse("2024-04-05T23:00:00.000Z"))
        val dateOfMarriageInput = DateOfMarriageFormInput(LocalDate.of(2024, 4, 6))
        val request             = FakeRequest()
          .withMethod("POST")
          .withFormUrlEncodedBody(
            "dateOfMarriage.year"  -> "2024",
            "dateOfMarriage.month" -> "4",
            "dateOfMarriage.day"   -> "6"
          )

        when(
          mockCachingService.put[DateOfMarriageFormInput](
            ArgumentMatchers.eq(CACHE_MARRIAGE_DATE),
            ArgumentMatchers.eq(dateOfMarriageInput)
          )(any(), any())
        )
          .thenReturn(Future.successful(dateOfMarriageInput))

        val result = controller.dateOfMarriageAction()(request)
        status(result)           shouldBe SEE_OTHER
        redirectLocation(result) shouldBe Some(controllers.transfer.routes.PartnersDetailsController.transfer().url)
      }

      "the dateOfMarriage is within the current tax year" in {
        val dateOfMarriageInput = DateOfMarriageFormInput(LocalDate.now().minusDays(1))
        val request             = FakeRequest()
          .withMethod("POST")
          .withFormUrlEncodedBody(
            "dateOfMarriage.year"  -> dateOfMarriageInput.dateOfMarriage.getYear.toString,
            "dateOfMarriage.month" -> s"0${dateOfMarriageInput.dateOfMarriage.getMonthValue.toString}",
            "dateOfMarriage.day"   -> dateOfMarriageInput.dateOfMarriage.getDayOfMonth.toString
          )

        when(
          mockCachingService.put[DateOfMarriageFormInput](
            ArgumentMatchers.eq(CACHE_MARRIAGE_DATE),
            ArgumentMatchers.eq(dateOfMarriageInput)
          )(any(), any())
        )
          .thenReturn(Future.successful(dateOfMarriageInput))

        val result = controller.dateOfMarriageAction()(request)
        status(result)           shouldBe SEE_OTHER
        redirectLocation(result) shouldBe Some(controllers.transfer.routes.PartnersDetailsController.transfer().url)
      }

    }
  }

  "redirectFromTransferAllowance" should {
    "redirect to the date of marriage page" in {
      val result = controller.redirectFromTransferAllowance()(FakeRequest(GET, "/transfer-allowance"))

      status(result)           shouldBe SEE_OTHER
      redirectLocation(result) shouldBe Some(controllers.transfer.routes.DateOfMarriageController.dateOfMarriage().url)
    }
  }

}
