package org.folio.readingroom.controller;

import static org.folio.readingroom.domain.dto.AccessLog.ActionEnum.ALLOWED;
import static org.folio.readingroom.domain.dto.AccessLog.ActionEnum.DENIED;
import static org.folio.readingroom.utils.HelperUtils.BAD_GATEWAY_SERVICE_POINT_ID;
import static org.folio.readingroom.utils.HelperUtils.ERROR_SERVICE_POINT_ID;
import static org.folio.readingroom.utils.HelperUtils.INVALID_SERVICE_POINT_ID;
import static org.folio.readingroom.utils.HelperUtils.READING_ROOM_ID;
import static org.folio.readingroom.utils.HelperUtils.READING_ROOM_NAME;
import static org.folio.readingroom.utils.HelperUtils.SERVICE_POINT_ID1;
import static org.folio.readingroom.utils.HelperUtils.SERVICE_POINT_ID2;
import static org.folio.readingroom.utils.HelperUtils.SERVICE_POINT_ID3;
import static org.folio.readingroom.utils.HelperUtils.SERVICE_POINT_NAME1;
import static org.folio.readingroom.utils.HelperUtils.SERVICE_POINT_NAME2;
import static org.folio.readingroom.utils.HelperUtils.createAccessLog;
import static org.folio.readingroom.utils.HelperUtils.createReadingRoom;
import static org.folio.readingroom.utils.HelperUtils.createServicePoint;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import javax.sql.DataSource;
import org.folio.readingroom.domain.dto.AccessLog;
import org.folio.readingroom.domain.dto.Metadata;
import org.folio.readingroom.domain.dto.ReadingRoom;
import org.folio.readingroom.repository.AccessLogRepository;
import org.folio.readingroom.repository.PatronPermissionRepository;
import org.folio.readingroom.repository.ReadingRoomRepository;
import org.folio.spring.integration.XOkapiHeaders;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

class ReadingRoomControllerTest extends BaseIT {

  private static final String UTC_MILLIS_PATTERN = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z";
  private static final String UUID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
  private static final String CREATED_DATE_RANGE =
    "createdDate>=2025-01-10T00:00:00 and createdDate<2025-01-20T00:00:00";

  @Autowired
  private ReadingRoomRepository readingRoomRepository;
  @Autowired
  private PatronPermissionRepository patronPermissionRepository;
  @Autowired
  private AccessLogRepository accessLogRepository;
  @Autowired
  private DataSource dataSource;

  @Test
  void testCreateReadingRoom() throws Exception {
    removeReadingRoomIfExists();
    ReadingRoom readingRoom = createReadingRoom(READING_ROOM_ID, false);
    var servicePoints = Set.of(createServicePoint(SERVICE_POINT_ID1, SERVICE_POINT_NAME1),
      createServicePoint(SERVICE_POINT_ID2, SERVICE_POINT_NAME2));
    readingRoom.servicePoints(servicePoints);

    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated())
      .andExpect(jsonPath("$.id").value(READING_ROOM_ID.toString()))
      .andExpect(jsonPath("$.name").value(READING_ROOM_NAME))
      .andExpect(jsonPath("$.isPublic").value(false))
      .andExpect(jsonPath("$.servicePoints").isArray())
      .andExpect(jsonPath("$.servicePoints", hasSize(2)))
      .andExpect(jsonPath("$.servicePoints[*].value",
        containsInAnyOrder(SERVICE_POINT_ID1.toString(), SERVICE_POINT_ID2.toString())))
      .andExpect(jsonPath("$.servicePoints[*].label",
        containsInAnyOrder(SERVICE_POINT_NAME1, SERVICE_POINT_NAME2)));
  }

  @Test
  void testCreateReadingRoomWithInvalidScenarios() throws Exception {
    removeReadingRoomIfExists();
    ReadingRoom readingRoom = createReadingRoom(READING_ROOM_ID, true);
    readingRoom.servicePoints(Set.of(createServicePoint(SERVICE_POINT_ID1, SERVICE_POINT_NAME1)));

    // creating Reading room
    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());

    // creating Reading room with existing id
    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(409))
      .andExpect(content().string(containsString("Reading room with id " + READING_ROOM_ID + " already exists")));

    readingRoom = createReadingRoom(UUID.randomUUID(), true);
    readingRoom.servicePoints(Set.of(createServicePoint(INVALID_SERVICE_POINT_ID, "test")));

    // creating Reading room with new id but with invalid servicePoint id
    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(422))
      .andExpect(content().string(containsString(
        "ServicePointId " + INVALID_SERVICE_POINT_ID + " doesn't exists in inventory")));

    readingRoom.servicePoints(Set.of(createServicePoint(BAD_GATEWAY_SERVICE_POINT_ID, "test")));

    // creating Reading room with new id but getting bad gateway during service point validation
    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(502));

    readingRoom.servicePoints(Set.of(createServicePoint(ERROR_SERVICE_POINT_ID, "test")));

    // creating Reading room with new id but getting exception during service point validation
    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(500));

    readingRoom = createReadingRoom(UUID.randomUUID(), true);
    readingRoom.servicePoints(Set.of(createServicePoint(SERVICE_POINT_ID1, SERVICE_POINT_NAME1),
      createServicePoint(SERVICE_POINT_ID2, SERVICE_POINT_NAME2)));

    // creating Reading room with new id but with servicePoint id already associated to another reading room
    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(422))
      .andExpect(content().string(containsString(
        "ServicePointId " + SERVICE_POINT_ID1 + " already associated with another Reading room")));

    readingRoom = createReadingRoom(UUID.randomUUID(), true);
    readingRoom.setName("");
    readingRoom.servicePoints(Set.of(createServicePoint(SERVICE_POINT_ID1, SERVICE_POINT_NAME1),
      createServicePoint(SERVICE_POINT_ID2, SERVICE_POINT_NAME2)));

    // creating Reading room with empty name
    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(422))
      .andExpect(content().string(containsString(
        "name size must be between 1 and 2147483647")));

    readingRoom = createReadingRoom(UUID.randomUUID(), true);
    var servicePoint = createServicePoint(SERVICE_POINT_ID1, SERVICE_POINT_NAME1);
    servicePoint.setLabel("");
    readingRoom.setServicePoints(Set.of(servicePoint));

    // creating Reading room with empty service point name
    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(422))
      .andExpect(content().string(containsString(
        "label size must be between 1 and 2147483647")));


    // creating Reading room without servicePoints
    readingRoom = createReadingRoom(UUID.randomUUID(), true);
    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(422))
      .andExpect(content().string(containsString(
        "servicePoints size must be between 1 and 2147483647")));

    // creating Reading room with duplicate reading room name
    readingRoom = createReadingRoom(UUID.randomUUID(), true);
    readingRoom.servicePoints(Set.of(createServicePoint(SERVICE_POINT_ID2, SERVICE_POINT_NAME2)));
    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(201));

    // creating Reading room without reading room object
    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(""))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(400));

  }

  @Test
  void testUpdateReadingRoom() throws Exception {
    removeReadingRoomIfExists();
    ReadingRoom readingRoom = createReadingRoom(READING_ROOM_ID, true);
    var servicePoints = Set.of(createServicePoint(SERVICE_POINT_ID1, SERVICE_POINT_NAME1),
      createServicePoint(SERVICE_POINT_ID2, SERVICE_POINT_NAME2));
    readingRoom.setServicePoints(servicePoints);

    // creating reading room with 2 service points
    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());

    readingRoom = createReadingRoom(READING_ROOM_ID, false);
    servicePoints = Set.of(createServicePoint(SERVICE_POINT_ID1, "test"));
    readingRoom.servicePoints(servicePoints);
    // updating reading room by updating service point's name and deleting 1 service point
    this.mockMvc.perform(
        put("/reading-room/" + READING_ROOM_ID)
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.id").value(READING_ROOM_ID.toString()))
      .andExpect(jsonPath("$.name").value(READING_ROOM_NAME))
      .andExpect(jsonPath("$.isPublic").value(false))
      .andExpect(jsonPath("$.servicePoints").isArray())
      .andExpect(jsonPath("$.servicePoints", hasSize(1)))
      .andExpect(jsonPath("$.servicePoints[0].value").value(SERVICE_POINT_ID1.toString()))
      .andExpect(jsonPath("$.servicePoints[0].label").value("test"));

    // updating reading room by changing name and ispublic and also adding new servicePoint
    readingRoom = createReadingRoom(READING_ROOM_ID, true);
    readingRoom.setName("test");
    servicePoints = Set.of(createServicePoint(SERVICE_POINT_ID1, SERVICE_POINT_NAME1),
      createServicePoint(SERVICE_POINT_ID2, SERVICE_POINT_NAME2));
    readingRoom.servicePoints(servicePoints);

    this.mockMvc.perform(
        put("/reading-room/" + READING_ROOM_ID)
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.id").value(READING_ROOM_ID.toString()))
      .andExpect(jsonPath("$.name").value("test"))
      .andExpect(jsonPath("$.isPublic").value(true))
      .andExpect(jsonPath("$.servicePoints").isArray())
      .andExpect(jsonPath("$.servicePoints", hasSize(2)))
      .andExpect(jsonPath("$.servicePoints[*].value",
        containsInAnyOrder(SERVICE_POINT_ID1.toString(), SERVICE_POINT_ID2.toString())))
      .andExpect(jsonPath("$.servicePoints[*].label",
        containsInAnyOrder(SERVICE_POINT_NAME1, SERVICE_POINT_NAME2)));
  }

  @Test
  void testUpdateReadingRoomInvalidScenarios() throws Exception {
    removeReadingRoomIfExists();
    var readingRoom1 = createReadingRoom(READING_ROOM_ID, true);
    var servicePoints1 = Set.of(createServicePoint(SERVICE_POINT_ID1, SERVICE_POINT_NAME1));
    readingRoom1.servicePoints(servicePoints1);

    // Try to update reading room which is not exists
    this.mockMvc.perform(
        put("/reading-room/" + READING_ROOM_ID)
          .content(asJsonString(readingRoom1))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(404))
      .andExpect(content().string(containsString(
        "Reading room with id " + READING_ROOM_ID + " doesn't exists")));

    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom1))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());

    var readingRoom2 = createReadingRoom(UUID.randomUUID(), true);
    readingRoom2.name("reading_room2");
    var servicePoints2 = Set.of(createServicePoint(SERVICE_POINT_ID3, "test"));
    readingRoom2.servicePoints(servicePoints2);

    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom2))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());

    // Try to update reading room 1 with servicePointId which is associated with reading room 2
    readingRoom1 = createReadingRoom(READING_ROOM_ID, false);
    readingRoom1.servicePoints(servicePoints2);

    this.mockMvc.perform(
        put("/reading-room/" + READING_ROOM_ID)
          .content(asJsonString(readingRoom1))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(422))
      .andExpect(content().string(containsString(
        "ServicePointId " + SERVICE_POINT_ID3 + " already associated with another Reading room")));

    // Try to update reading room 1 with invalid servicePointId
    readingRoom1 = createReadingRoom(READING_ROOM_ID, false);
    readingRoom1.servicePoints(Set.of(createServicePoint(INVALID_SERVICE_POINT_ID, "test")));

    this.mockMvc.perform(
        put("/reading-room/" + READING_ROOM_ID)
          .content(asJsonString(readingRoom1))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(422))
      .andExpect(content().string(containsString(
        "ServicePointId " + INVALID_SERVICE_POINT_ID + " doesn't exists in inventory")));

    // Try to update reading room with invalid id in path param
    this.mockMvc.perform(
        put("/reading-room/" + UUID.randomUUID())
          .content(asJsonString(readingRoom1))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(422))
      .andExpect(content().string(containsString(
        "The ID provided in the request URL does not match the ID of the resource in the request body")));

  }

  @Test
  void testGetReadingRoom() throws Exception {
    removeReadingRoomIfExists();

    //No reading room is created so there will be 0 record in get call
    this.mockMvc.perform(
        get("/reading-room")
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("totalRecords").value(0))
      .andExpect(jsonPath("readingRooms").isArray())
      .andExpect(jsonPath("readingRooms", hasSize(0)));

    var readingRoom1 = createReadingRoom(READING_ROOM_ID, false);
    var servicePoints1 = Set.of(createServicePoint(SERVICE_POINT_ID1, SERVICE_POINT_NAME1));
    readingRoom1.servicePoints(servicePoints1);

    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom1))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());

    //1 reading room is created so there will be 1 record in get call
    this.mockMvc.perform(
        get("/reading-room")
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("totalRecords").value(1))
      .andExpect(jsonPath("readingRooms").isArray())
      .andExpect(jsonPath("readingRooms", hasSize(1)))
      .andExpect(jsonPath("$.readingRooms[0].id",
        containsString(READING_ROOM_ID.toString())))
      .andExpect(jsonPath("$.readingRooms[0].name",
        containsString(READING_ROOM_NAME)))
      .andExpect(jsonPath("$.readingRooms[0].isPublic")
        .value(false))
      .andExpect(jsonPath("$.readingRooms[0].servicePoints[0].value",
        containsString(SERVICE_POINT_ID1.toString())))
      .andExpect(jsonPath("$.readingRooms[0].servicePoints[0].label",
        containsString(SERVICE_POINT_NAME1)));


    var readingRoomId = UUID.randomUUID();
    var readingRoom2 = createReadingRoom(readingRoomId, true);
    readingRoom2.setName("test");
    var servicePoints2 = Set.of(createServicePoint(SERVICE_POINT_ID2, SERVICE_POINT_NAME2));
    readingRoom2.servicePoints(servicePoints2);

    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom2))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());

    //2 reading rooms are created so there will be 2 records in get call
    this.mockMvc.perform(
        get("/reading-room")
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("totalRecords").value(2))
      .andExpect(jsonPath("readingRooms").isArray())
      .andExpect(jsonPath("readingRooms", hasSize(2)))
      .andExpect(jsonPath("$.readingRooms[*].id",
        containsInAnyOrder(READING_ROOM_ID.toString(), readingRoomId.toString())))
      .andExpect(jsonPath("$.readingRooms[*].name",
        containsInAnyOrder(READING_ROOM_NAME, "test")))
      .andExpect(jsonPath("$.readingRooms[*].isPublic",
        containsInAnyOrder(true, false)))
      .andExpect(jsonPath("$.readingRooms[*].servicePoints[*].value",
        containsInAnyOrder(SERVICE_POINT_ID1.toString(), SERVICE_POINT_ID2.toString())))
      .andExpect(jsonPath("$.readingRooms[*].servicePoints[*].label",
        containsInAnyOrder(SERVICE_POINT_NAME1, SERVICE_POINT_NAME2)));
  }

  @Test
  void testGetReadingRoomNotIncludingDeleted() throws Exception {
    removeReadingRoomIfExists();
    ReadingRoom readingRoom = createReadingRoom(READING_ROOM_ID, false);
    var servicePoints = Set.of(createServicePoint(SERVICE_POINT_ID1, SERVICE_POINT_NAME1),
      createServicePoint(SERVICE_POINT_ID2, SERVICE_POINT_NAME2));
    readingRoom.servicePoints(servicePoints);
    //creating 1 reading room record
    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());
    //soft deleting that record
    this.mockMvc.perform(delete("/reading-room/" + READING_ROOM_ID)
        .headers(defaultHeaders()))
      .andExpect(status().isNoContent());
    //since the only record present is deleted when we retrieve we get 0 records
    this.mockMvc.perform(
        get("/reading-room")
          .param("includeDeleted", "false")
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("totalRecords").value(0))
      .andExpect(jsonPath("readingRooms").isArray())
      .andExpect(jsonPath("readingRooms", hasSize(0)));

    removeReadingRoomIfExists();

    //creating 2 reading room records
    ReadingRoom readingRoom2 = createReadingRoom(READING_ROOM_ID, false);
    var servicePointsForReadingRoom2 = Set.of(createServicePoint(SERVICE_POINT_ID1, SERVICE_POINT_NAME1));
    readingRoom2.servicePoints(servicePointsForReadingRoom2);

    var readingRoomIdForReadingRoom3 = UUID.randomUUID();
    var readingRoom3 = createReadingRoom(readingRoomIdForReadingRoom3, true);
    readingRoom3.setName("test");
    var servicePoints3 = Set.of(createServicePoint(SERVICE_POINT_ID2, SERVICE_POINT_NAME2));
    readingRoom3.servicePoints(servicePoints3);

    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom2))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());

    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom3))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());

    //soft deleting  1 record
    this.mockMvc.perform(delete("/reading-room/" + readingRoomIdForReadingRoom3)
        .headers(defaultHeaders()))
      .andExpect(status().isNoContent());

    //as one record is soft deleted we  retrieve only 1 non deleted record
    this.mockMvc.perform(
        get("/reading-room")
          .param("includeDeleted", "false")
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("totalRecords").value(1))
      .andExpect(jsonPath("readingRooms").isArray())
      .andExpect(jsonPath("readingRooms", hasSize(1)))
      .andExpect(jsonPath("$.readingRooms[0].id",
        containsString(READING_ROOM_ID.toString())))
      .andExpect(jsonPath("$.readingRooms[0].name",
        containsString(READING_ROOM_NAME)))
      .andExpect(jsonPath("$.readingRooms[0].isPublic")
        .value(false))
      .andExpect(jsonPath("$.readingRooms[0].servicePoints[0].value",
        containsString(SERVICE_POINT_ID1.toString())))
      .andExpect(jsonPath("$.readingRooms[0].servicePoints[0].label",
        containsString(SERVICE_POINT_NAME1)));
  }

  @Test
  void testGetReadingRoomIncludingDeleted() throws Exception {
    removeReadingRoomIfExists();
    //creating 2 reading room records
    ReadingRoom readingRoom1 = createReadingRoom(READING_ROOM_ID, false);
    var servicePoints1 = Set.of(createServicePoint(SERVICE_POINT_ID1, SERVICE_POINT_NAME1));
    readingRoom1.servicePoints(servicePoints1);

    var readingRoomIdForReadingRoom2 = UUID.randomUUID();
    var readingRoom2 = createReadingRoom(readingRoomIdForReadingRoom2, true);
    readingRoom2.setName("test");
    var servicePoints2 = Set.of(createServicePoint(SERVICE_POINT_ID2, SERVICE_POINT_NAME2));
    readingRoom2.servicePoints(servicePoints2);

    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom1))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());

    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom2))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());

    //soft deleting  1 record
    this.mockMvc.perform(delete("/reading-room/" + readingRoomIdForReadingRoom2)
        .headers(defaultHeaders()))
      .andExpect(status().isNoContent());

    //as includingDeleted flag is true we get all deleted and non deleted records
    this.mockMvc.perform(
        get("/reading-room")
          .headers(defaultHeaders())
          .param("includeDeleted", "true")
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("totalRecords").value(2))
      .andExpect(jsonPath("readingRooms").isArray())
      .andExpect(jsonPath("readingRooms", hasSize(2)))
      .andExpect(jsonPath("$.readingRooms[*].id",
        containsInAnyOrder(READING_ROOM_ID.toString(), readingRoomIdForReadingRoom2.toString())))
      .andExpect(jsonPath("$.readingRooms[*].name",
        containsInAnyOrder(READING_ROOM_NAME, "test")))
      .andExpect(jsonPath("$.readingRooms[*].isPublic",
        containsInAnyOrder(true, false)))
      .andExpect(jsonPath("$.readingRooms[*].servicePoints[*].value",
        containsInAnyOrder(SERVICE_POINT_ID1.toString())))
      .andExpect(jsonPath("$.readingRooms[*].servicePoints[*].label",
        containsInAnyOrder(SERVICE_POINT_NAME1)));

  }

  @Test
  void testDeleteReadingRoom() throws Exception {
    removeReadingRoomIfExists();
    ReadingRoom readingRoom = createReadingRoom(READING_ROOM_ID, false);
    var servicePoints = Set.of(createServicePoint(SERVICE_POINT_ID1, SERVICE_POINT_NAME1),
      createServicePoint(SERVICE_POINT_ID2, SERVICE_POINT_NAME2));
    readingRoom.servicePoints(servicePoints);
    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());
    this.mockMvc.perform(delete("/reading-room/" + READING_ROOM_ID)
        .headers(defaultHeaders()))
      .andExpect(status().isNoContent());

    // Trying to create one more reading room with same servicePoints which was associated with deleted RR
    readingRoom = createReadingRoom(UUID.randomUUID(), false);
    readingRoom.servicePoints(servicePoints);
    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());
  }

  @Test
  void testDeleteReadingRoomWithInvalidScenario() throws Exception {
    removeReadingRoomIfExists();
    this.mockMvc.perform(delete("/reading-room/" + READING_ROOM_ID)
        .headers(defaultHeaders()))
      .andExpect(status().is(404))
      .andExpect(content().string(containsString(
        "Reading room with id " + READING_ROOM_ID + " doesn't exists")));

  }

  @Test
  void testCreateAccessLog() throws Exception {
    removeReadingRoomIfExists();
    var accessLog = createAccessLog(UUID.randomUUID(), ALLOWED);
    this.mockMvc.perform(post("/reading-room/" + UUID.randomUUID() + "/access-log")
        .content(asJsonString(accessLog))
        .headers(defaultHeaders())
        .contentType(MediaType.APPLICATION_JSON)
        .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(422));

    var readingRoom1 = createReadingRoom(READING_ROOM_ID, false);
    var servicePoints1 = Set.of(createServicePoint(SERVICE_POINT_ID1, SERVICE_POINT_NAME1));
    readingRoom1.servicePoints(servicePoints1);

    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom1))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());

    this.mockMvc.perform(post("/reading-room/" + READING_ROOM_ID + "/access-log")
        .content(asJsonString(accessLog))
        .headers(defaultHeaders())
        .contentType(MediaType.APPLICATION_JSON)
        .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(201));

    this.mockMvc.perform(post("/reading-room/" + READING_ROOM_ID + "/access-log")
        .content(asJsonString(accessLog))
        .headers(defaultHeaders())
        .contentType(MediaType.APPLICATION_JSON)
        .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(409))
      .andExpect(jsonPath("$.errors[0].message", is("Access log with id " + accessLog.getId() + " already exists")));
  }

  @Test
  void testCreateAccessLogWithEmptyBody_returns422NamingEachRequiredField() throws Exception {
    prepareReadingRoom();
    postAccessLogJson(READING_ROOM_ID, "{}")
      .andExpect(status().is(422))
      .andExpect(jsonPath("$.total_records", is(6)))
      .andExpect(jsonPath("$.errors[*].code", everyItem(is("VALIDATION_ERROR"))))
      .andExpect(jsonPath("$.errors[*].message", containsInAnyOrder("readingRoomId must not be null",
        "readingRoomName must not be null", "servicePointId must not be null", "userId must not be null",
        "patronId must not be null", "action must not be null")))
      .andExpect(jsonPath("$.errors[*].parameters[0].key", containsInAnyOrder("readingRoomId", "readingRoomName",
        "servicePointId", "userId", "patronId", "action")))
      .andExpect(jsonPath("$.errors[*].parameters[0].value", everyItem(is("null"))));
    assertAccessLogCount(0);
  }

  @ParameterizedTest
  @ValueSource(strings = {"readingRoomName", "servicePointId", "userId", "patronId", "action"})
  void testCreateAccessLogWithRequiredFieldMissingOrNull_returns422NamingIt(String field) throws Exception {
    prepareReadingRoom();
    var withoutField = accessLogJson(createAccessLog(UUID.randomUUID(), ALLOWED));
    withoutField.remove(field);
    var withNullField = accessLogJson(createAccessLog(UUID.randomUUID(), ALLOWED)).putNull(field);
    for (var json : List.of(withoutField, withNullField)) {
      postAccessLogJson(READING_ROOM_ID, json.toString())
        .andExpect(status().is(422))
        .andExpect(jsonPath("$.total_records", is(1)))
        .andExpect(jsonPath("$.errors[0].message", is(field + " must not be null")))
        .andExpect(jsonPath("$.errors[0].parameters", hasSize(1)))
        .andExpect(jsonPath("$.errors[0].parameters[0].key", is(field)))
        .andExpect(jsonPath("$.errors[0].parameters[0].value", is("null")));
    }
    assertAccessLogCount(0);
  }

  @Test
  void testCreateAccessLogWithEmptyReadingRoomName_returns422() throws Exception {
    prepareReadingRoom();
    postAccessLog(createAccessLog(UUID.randomUUID(), ALLOWED).readingRoomName(""), defaultHeaders())
      .andExpect(status().is(422))
      .andExpect(jsonPath("$.errors[0].message", is("readingRoomName size must be between 1 and 2147483647")))
      .andExpect(jsonPath("$.errors[0].parameters[0].key", is("readingRoomName")))
      .andExpect(jsonPath("$.errors[0].parameters[0].value", is("")));
    assertAccessLogCount(0);
  }

  @Test
  void testCreateAccessLogForUnknownReadingRoom_returns404() throws Exception {
    removeReadingRoomIfExists();
    postAccessLog(createAccessLog(UUID.randomUUID(), ALLOWED), defaultHeaders())
      .andExpect(status().isNotFound())
      .andExpect(jsonPath("$.errors[0].code", is("NOT_FOUND_ERROR")))
      .andExpect(jsonPath("$.errors[0].message", is("Reading room with id " + READING_ROOM_ID + " doesn't exists")));
    assertAccessLogCount(0);
  }

  @Test
  void testCreateAccessLogWithMismatchAndUnknownReadingRoom_returns422() throws Exception {
    removeReadingRoomIfExists();
    postAccessLogJson(UUID.randomUUID(), accessLogJson(createAccessLog(UUID.randomUUID(), ALLOWED)).toString())
      .andExpect(status().is(422))
      .andExpect(jsonPath("$.errors[0].message", is("The reading room ID provided in the request URL does not match"
        + " the ID of the resource in the request body")));
  }

  @Test
  void testCreateAccessLogWithoutId_returns201WithGeneratedId() throws Exception {
    prepareReadingRoom();
    var body = postAccessLog(createAccessLog(null, ALLOWED), defaultHeaders())
      .andExpect(status().isCreated())
      .andExpect(jsonPath("$.id", matchesPattern(UUID_PATTERN)))
      .andReturn().getResponse().getContentAsString();
    assertTrue(getAccessLogIds(null).contains(JsonPath.<String>read(body, "$.id")));
  }

  @Test
  void testCreateAccessLogWithNullId_returns201WithGeneratedId() throws Exception {
    prepareReadingRoom();
    var json = accessLogJson(createAccessLog(null, ALLOWED)).putNull("id").toString();
    var body = postAccessLogJson(READING_ROOM_ID, json)
      .andExpect(status().isCreated())
      .andExpect(jsonPath("$.id", matchesPattern(UUID_PATTERN)))
      .andReturn().getResponse().getContentAsString();
    assertTrue(getAccessLogIds(null).contains(JsonPath.<String>read(body, "$.id")));
  }

  @Test
  void testCreateAccessLogForSoftDeletedReadingRoom_returns201() throws Exception {
    prepareReadingRoom();
    this.mockMvc.perform(delete("/reading-room/" + READING_ROOM_ID).headers(defaultHeaders()))
      .andExpect(status().isNoContent());
    postAccessLog(createAccessLog(UUID.randomUUID(), ALLOWED), defaultHeaders())
      .andExpect(status().isCreated());
  }

  @Test
  void testCreateAccessLogWithMalformedUuid_returns400NamingField() throws Exception {
    prepareReadingRoom();
    var json = accessLogJson(createAccessLog(UUID.randomUUID(), ALLOWED)).put("userId", "abc");
    assertBadRequest(postAccessLogJson(READING_ROOM_ID, json.toString()), "userId", "userId must be a valid UUID");
    assertAccessLogCount(0);
  }

  @Test
  void testCreateAccessLogWithNumberAsUuid_returns400NamingField() throws Exception {
    prepareReadingRoom();
    var json = accessLogJson(createAccessLog(UUID.randomUUID(), ALLOWED)).put("userId", 5);
    assertBadRequest(postAccessLogJson(READING_ROOM_ID, json.toString()), "userId", "userId must be a valid UUID");
  }

  @Test
  void testCreateAccessLogWithUnknownAction_returns400NamingField() throws Exception {
    prepareReadingRoom();
    var json = accessLogJson(createAccessLog(UUID.randomUUID(), ALLOWED)).put("action", "MAYBE");
    assertBadRequest(postAccessLogJson(READING_ROOM_ID, json.toString()), "action",
      "action must be one of [ALLOWED, DENIED]");
  }

  @Test
  void testCreateAccessLogWithLowercaseAction_returns400NamingField() throws Exception {
    prepareReadingRoom();
    var json = accessLogJson(createAccessLog(UUID.randomUUID(), ALLOWED)).put("action", "allowed");
    assertBadRequest(postAccessLogJson(READING_ROOM_ID, json.toString()), "action",
      "action must be one of [ALLOWED, DENIED]");
  }

  @Test
  void testCreateAccessLogWithMalformedNestedUuid_returns400NamingPath() throws Exception {
    prepareReadingRoom();
    var json = accessLogJson(createAccessLog(UUID.randomUUID(), ALLOWED));
    json.putObject("metadata").put("createdByUserId", "abc");
    assertBadRequest(postAccessLogJson(READING_ROOM_ID, json.toString()),
      "metadata.createdByUserId", "metadata.createdByUserId must be a valid UUID");
  }

  @Test
  void testCreateAccessLogWithInvalidJson_returns400() throws Exception {
    prepareReadingRoom();
    postAccessLogJson(READING_ROOM_ID, "{not json")
      .andExpect(status().isBadRequest())
      .andExpect(jsonPath("$.errors[0].code", is("VALIDATION_ERROR")));
  }

  @Test
  void testCreateAccessLogWithSyntaxErrorInNestedObject_returns400WithParseMessage() throws Exception {
    prepareReadingRoom();
    var json = accessLogJson(createAccessLog(UUID.randomUUID(), ALLOWED)).toString();
    var brokenJson = json.substring(0, json.length() - 1) + ",\"metadata\":{\"createdByUserId\" \"abc\"}}";
    postAccessLogJson(READING_ROOM_ID, brokenJson)
      .andExpect(status().isBadRequest())
      .andExpect(jsonPath("$.errors[0].code", is("VALIDATION_ERROR")))
      .andExpect(jsonPath("$.errors[0].message", startsWith("JSON parse error")))
      .andExpect(jsonPath("$.errors[0].parameters").isEmpty());
  }

  @Test
  void testCreateReadingRoomWithMalformedId_returns400NamingField() throws Exception {
    removeReadingRoomIfExists();
    var readingRoom = createReadingRoom(READING_ROOM_ID, false)
      .servicePoints(Set.of(createServicePoint(SERVICE_POINT_ID1, SERVICE_POINT_NAME1)));
    ObjectNode json = OBJECT_MAPPER.valueToTree(readingRoom);
    json.put("id", "abc");
    assertBadRequest(this.mockMvc.perform(post("/reading-room")
        .content(json.toString())
        .headers(defaultHeaders())
        .contentType(MediaType.APPLICATION_JSON)
        .accept(MediaType.APPLICATION_JSON)), "id", "id must be a valid UUID");
  }

  @Test
  void testCreateAndGetAccessLog() throws Exception {
    removeReadingRoomIfExists();
    var readingRoomId1 = UUID.randomUUID();
    var readingRoomName1 = "readingRoomName1";
    var readingRoom1 = createReadingRoom(readingRoomId1, false);
    readingRoom1.setName(readingRoomName1);
    var servicePoints1 = Set.of(createServicePoint(SERVICE_POINT_ID1, SERVICE_POINT_NAME1));
    readingRoom1.servicePoints(servicePoints1);

    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom1))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());

    var readingRoomId2 = UUID.randomUUID();
    var readingRoom2 = createReadingRoom(readingRoomId2, false);
    var readingRoomName2 = "readingRoomName2";
    readingRoom2.setName(readingRoomName2);
    var servicePoints2 = Set.of(createServicePoint(SERVICE_POINT_ID2, SERVICE_POINT_NAME2));
    readingRoom2.servicePoints(servicePoints2);

    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom2))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());

    // access log entry is created for readingRoomId1
    var accessLog1 = createAccessLog(UUID.randomUUID(), readingRoomId1, SERVICE_POINT_ID1, readingRoomName1, ALLOWED);

    this.mockMvc.perform(post("/reading-room/" + readingRoomId1 + "/access-log")
        .content(asJsonString(accessLog1))
        .headers(defaultHeaders())
        .contentType(MediaType.APPLICATION_JSON)
        .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(201));

    // access log entry is created for readingRoomId2
    var accessLog2 = createAccessLog(UUID.randomUUID(), readingRoomId2, SERVICE_POINT_ID2, readingRoomName2, DENIED);

    this.mockMvc.perform(post("/reading-room/" + readingRoomId2 + "/access-log")
        .content(asJsonString(accessLog2))
        .headers(defaultHeaders())
        .contentType(MediaType.APPLICATION_JSON)
        .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().is(201));

    // No cql query is passed, so it will fetch all the records
    this.mockMvc.perform(
        get("/reading-room/access-log")
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("totalRecords").value(2))
      .andExpect(jsonPath("accessLogs").isArray())
      .andExpect(jsonPath("accessLogs", hasSize(2)))
      .andExpect(jsonPath("$.accessLogs[*].readingRoomId",
        containsInAnyOrder(readingRoomId1.toString(), readingRoomId2.toString())));

    // passing valid readingRoomId in cql query
    this.mockMvc.perform(
        get("/reading-room/access-log")
          .param("query", "readingRoomId=" + readingRoomId1)
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("totalRecords").value(1))
      .andExpect(jsonPath("accessLogs").isArray())
      .andExpect(jsonPath("accessLogs", hasSize(1)))
      .andExpect(jsonPath("$.accessLogs[0].readingRoomId",
        containsString(readingRoomId1.toString())));

    // passing valid readingRoomName and servicePointId in cql query
    this.mockMvc.perform(
        get("/reading-room/access-log")
          .param("query", "readingRoomName=" + readingRoomName2 + " and servicePointId=" + SERVICE_POINT_ID2)
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("totalRecords").value(1))
      .andExpect(jsonPath("accessLogs").isArray())
      .andExpect(jsonPath("accessLogs", hasSize(1)))
      .andExpect(jsonPath("$.accessLogs[0].readingRoomId",
        containsString(readingRoomId2.toString())));

    // passing valid readingRoomName and action in cql query
    this.mockMvc.perform(
        get("/reading-room/access-log")
          .param("query", "action=ALLOWED")
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("totalRecords").value(1))
      .andExpect(jsonPath("accessLogs").isArray())
      .andExpect(jsonPath("accessLogs", hasSize(1)))
      .andExpect(jsonPath("$.accessLogs[0].readingRoomId", is(readingRoomId1.toString())));

    // passing valid readingRoomName and action in cql query
    this.mockMvc.perform(
        get("/reading-room/access-log")
          .param("query", "action=DENIED")
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("totalRecords").value(1))
      .andExpect(jsonPath("accessLogs").isArray())
      .andExpect(jsonPath("accessLogs", hasSize(1)))
      .andExpect(jsonPath("$.accessLogs[0].readingRoomId", is(readingRoomId2.toString())));

    // Passing invalid readingRoomId in cql query
    this.mockMvc.perform(
        get("/reading-room/access-log")
          .param("query", "readingRoomId=" + UUID.randomUUID() + " and servicePointId=" + SERVICE_POINT_ID2)
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("totalRecords").value(0))
      .andExpect(jsonPath("accessLogs").isArray())
      .andExpect(jsonPath("accessLogs", hasSize(0)));
  }

  @Test
  void testCreateAccessLogReturnsMetadata() throws Exception {
    removeReadingRoomIfExists();
    createReadingRoomWithServicePoint(READING_ROOM_ID, SERVICE_POINT_ID1);

    var body = postAccessLog(createAccessLog(UUID.randomUUID(), ALLOWED), defaultHeaders())
      .andExpect(status().isCreated())
      .andExpect(jsonPath("$.metadata.createdDate", matchesPattern(UTC_MILLIS_PATTERN)))
      .andExpect(jsonPath("$.metadata.createdByUserId").value(okapiUserId()))
      .andReturn().getResponse().getContentAsString();

    String createdDate = JsonPath.read(body, "$.metadata.createdDate");
    assertEquals(createdDate, JsonPath.read(body, "$.metadata.updatedDate"));
    assertEquals(okapiUserId(), JsonPath.read(body, "$.metadata.updatedByUserId"));
    var age = Duration.between(Instant.parse(createdDate), Instant.now()).abs();
    assertTrue(age.compareTo(Duration.ofMinutes(1)) < 0);
  }

  @Test
  void testCreateAccessLogIgnoresClientSuppliedMetadata() throws Exception {
    removeReadingRoomIfExists();
    createReadingRoomWithServicePoint(READING_ROOM_ID, SERVICE_POINT_ID1);
    var bogusUser = UUID.randomUUID();
    var accessLog = createAccessLog(UUID.randomUUID(), ALLOWED)
      .metadata(new Metadata().createdDate("2000-01-01T00:00:00.000Z").createdByUserId(bogusUser)
        .updatedDate("2000-01-02T00:00:00.000Z").updatedByUserId(bogusUser));

    postAccessLog(accessLog, defaultHeaders())
      .andExpect(status().isCreated())
      .andExpect(jsonPath("$.metadata.createdDate", not("2000-01-01T00:00:00.000Z")))
      .andExpect(jsonPath("$.metadata.updatedDate", not("2000-01-02T00:00:00.000Z")))
      .andExpect(jsonPath("$.metadata.createdByUserId").value(okapiUserId()))
      .andExpect(jsonPath("$.metadata.updatedByUserId").value(okapiUserId()));

    this.mockMvc.perform(
        get("/reading-room/access-log")
          .param("query", "readingRoomId=" + READING_ROOM_ID)
          .headers(defaultHeaders())
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.accessLogs[0].metadata.createdByUserId").value(okapiUserId()))
      .andExpect(jsonPath("$.accessLogs[0].metadata.createdDate", not("2000-01-01T00:00:00.000Z")))
      .andExpect(jsonPath("$.accessLogs[0].metadata.updatedDate", not("2000-01-02T00:00:00.000Z")));
  }

  @Test
  void testCreateAccessLogAcceptsEmptyAndPartialClientMetadata() throws Exception {
    removeReadingRoomIfExists();
    createReadingRoomWithServicePoint(READING_ROOM_ID, SERVICE_POINT_ID1);
    var withEmptyMetadata = createAccessLog(UUID.randomUUID(), ALLOWED).metadata(new Metadata());
    var withPartialMetadata = createAccessLog(UUID.randomUUID(), DENIED)
      .metadata(new Metadata().createdByUserId(UUID.randomUUID()));

    for (var accessLog : List.of(withEmptyMetadata, withPartialMetadata)) {
      postAccessLog(accessLog, defaultHeaders())
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.metadata.createdDate", matchesPattern(UTC_MILLIS_PATTERN)))
        .andExpect(jsonPath("$.metadata.createdByUserId").value(okapiUserId()));
    }
  }

  @Test
  void testCreateAccessLogWithoutOkapiUserIdOmitsUserIds() throws Exception {
    removeReadingRoomIfExists();
    createReadingRoomWithServicePoint(READING_ROOM_ID, SERVICE_POINT_ID1);
    var headers = defaultHeaders();
    headers.remove(XOkapiHeaders.USER_ID);

    postAccessLog(createAccessLog(UUID.randomUUID(), ALLOWED), headers)
      .andExpect(status().isCreated())
      .andExpect(jsonPath("$.metadata.createdDate", matchesPattern(UTC_MILLIS_PATTERN)))
      .andExpect(jsonPath("$.metadata.updatedDate", matchesPattern(UTC_MILLIS_PATTERN)))
      .andExpect(jsonPath("$.metadata.createdByUserId").doesNotExist())
      .andExpect(jsonPath("$.metadata.updatedByUserId").doesNotExist());
  }

  @Test
  void testGetAccessLogsReturnMetadataForEveryEntry() throws Exception {
    removeReadingRoomIfExists();
    createReadingRoomWithServicePoint(READING_ROOM_ID, SERVICE_POINT_ID1);
    postAccessLog(createAccessLog(UUID.randomUUID(), ALLOWED), defaultHeaders()).andExpect(status().isCreated());
    postAccessLog(createAccessLog(UUID.randomUUID(), DENIED), defaultHeaders()).andExpect(status().isCreated());

    var body = this.mockMvc.perform(
        get("/reading-room/access-log")
          .headers(defaultHeaders())
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.totalRecords").value(2))
      .andExpect(jsonPath("$.accessLogs[*].metadata.createdDate", hasSize(2)))
      .andExpect(jsonPath("$.accessLogs[*].metadata.createdDate", everyItem(matchesPattern(UTC_MILLIS_PATTERN))))
      .andReturn().getResponse().getContentAsString();

    List<String> created = JsonPath.read(body, "$.accessLogs[*].metadata.createdDate");
    List<String> updated = JsonPath.read(body, "$.accessLogs[*].metadata.updatedDate");
    assertEquals(created, updated);
  }

  @Test
  void testGetAccessLogLegacyEntryWithoutNameServicePointAndUpdatedFields() throws Exception {
    removeReadingRoomIfExists();
    createReadingRoomWithServicePoint(READING_ROOM_ID, SERVICE_POINT_ID1);
    var legacyId = UUID.randomUUID();
    insertLegacyAccessLog(legacyId);
    var originalZone = TimeZone.getDefault();
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    try {
      this.mockMvc.perform(
          get("/reading-room/access-log")
            .param("query", "readingRoomId=" + READING_ROOM_ID)
            .headers(defaultHeaders())
            .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalRecords").value(1))
        .andExpect(jsonPath("$.accessLogs[0].id").value(legacyId.toString()))
        .andExpect(jsonPath("$.accessLogs[0].readingRoomName").doesNotExist())
        .andExpect(jsonPath("$.accessLogs[0].servicePointId").doesNotExist())
        .andExpect(jsonPath("$.accessLogs[0].metadata.createdDate").value("2025-01-15T10:20:30.123Z"))
        .andExpect(jsonPath("$.accessLogs[0].metadata.updatedDate").value("2025-01-15T10:20:30.123Z"))
        .andExpect(jsonPath("$.accessLogs[0].metadata.createdByUserId").doesNotExist())
        .andExpect(jsonPath("$.accessLogs[0].metadata.updatedByUserId").doesNotExist());
    } finally {
      TimeZone.setDefault(originalZone);
    }
  }

  @Test
  void testGetAccessLogsByCreatedDateRange_returnsEntriesWithinRange() throws Exception {
    prepareReadingRoom();
    insertAccessLog("2025-01-09T23:59:59");
    var atLowerBound = insertAccessLog("2025-01-10T00:00:00");
    var insideRange = insertAccessLog("2025-01-15T12:00:00");
    // the upper bound is exclusive
    insertAccessLog("2025-01-20T00:00:00");

    assertThat(getAccessLogIds(CREATED_DATE_RANGE), containsInAnyOrder(atLowerBound, insideRange));
  }

  @Test
  void testGetAccessLogsByCreatedDateRangeAndExistingFilter_returnsEntriesMatchingBoth() throws Exception {
    prepareReadingRoom();
    var otherRoomId = UUID.randomUUID();
    createReadingRoomWithServicePoint(otherRoomId, SERVICE_POINT_ID2);
    // in the range, but nothing else matches
    insertAccessLog("2025-01-15T12:00:00",
      createAccessLog(UUID.randomUUID(), otherRoomId, SERVICE_POINT_ID2, READING_ROOM_NAME, ALLOWED));
    var matching = createAccessLog(UUID.randomUUID(), DENIED);
    insertAccessLog("2025-01-15T12:00:00", matching);
    // everything else matches, but it is out of the range
    insertAccessLog("2025-01-20T00:00:00",
      createAccessLog(UUID.randomUUID(), DENIED).userId(matching.getUserId()).patronId(matching.getPatronId()));

    var filters = List.of("readingRoomId==" + READING_ROOM_ID, "servicePointId==" + SERVICE_POINT_ID1,
      "userId==" + matching.getUserId(), "patronId==" + matching.getPatronId(), "action==DENIED");
    for (var filter : filters) {
      assertEquals(List.of(matching.getId().toString()),
        getAccessLogIds(filter + " and " + CREATED_DATE_RANGE), filter);
    }
  }

  @Test
  void testGetAccessLogsByCreatedDateRangeSortedByCreatedDate_returnsEntriesInOrder() throws Exception {
    prepareReadingRoom();
    insertAccessLog("2025-01-20T00:00:00");
    // stored neither in ascending nor in descending order
    var middle = insertAccessLog("2025-01-15T12:00:00");
    var oldest = insertAccessLog("2025-01-10T00:00:00");
    var newest = insertAccessLog("2025-01-19T23:59:59");

    assertEquals(List.of(oldest, middle, newest),
      getAccessLogIds(CREATED_DATE_RANGE + " sortby createdDate/sort.ascending"));
    assertEquals(List.of(newest, middle, oldest),
      getAccessLogIds(CREATED_DATE_RANGE + " sortby createdDate/sort.descending"));
  }

  private void createReadingRoomWithServicePoint(UUID readingRoomId, UUID servicePointId) throws Exception {
    var readingRoom = createReadingRoom(readingRoomId, false);
    readingRoom.servicePoints(Set.of(createServicePoint(servicePointId, SERVICE_POINT_NAME1)));
    this.mockMvc.perform(
        post("/reading-room")
          .content(asJsonString(readingRoom))
          .headers(defaultHeaders())
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isCreated());
  }

  private void prepareReadingRoom() throws Exception {
    removeReadingRoomIfExists();
    createReadingRoomWithServicePoint(READING_ROOM_ID, SERVICE_POINT_ID1);
  }

  private List<String> getAccessLogIds(String query) throws Exception {
    var request = get("/reading-room/access-log")
      .param("limit", "100")
      .headers(defaultHeaders())
      .accept(MediaType.APPLICATION_JSON);
    if (query != null) {
      request.param("query", query);
    }
    var body = this.mockMvc.perform(request)
      .andExpect(status().isOk())
      .andReturn().getResponse().getContentAsString();
    return JsonPath.read(body, "$.accessLogs[*].id");
  }

  private ResultActions postAccessLog(AccessLog accessLog, HttpHeaders headers) throws Exception {
    return this.mockMvc.perform(
      post("/reading-room/" + accessLog.getReadingRoomId() + "/access-log")
        .content(asJsonString(accessLog))
        .headers(headers)
        .contentType(MediaType.APPLICATION_JSON)
        .accept(MediaType.APPLICATION_JSON));
  }

  private ResultActions postAccessLogJson(UUID readingRoomId, String json) throws Exception {
    return this.mockMvc.perform(
      post("/reading-room/" + readingRoomId + "/access-log")
        .content(json)
        .headers(defaultHeaders())
        .contentType(MediaType.APPLICATION_JSON)
        .accept(MediaType.APPLICATION_JSON));
  }

  private static ObjectNode accessLogJson(AccessLog accessLog) {
    return OBJECT_MAPPER.valueToTree(accessLog);
  }

  private void assertAccessLogCount(int expected) throws Exception {
    this.mockMvc.perform(get("/reading-room/access-log")
        .headers(defaultHeaders())
        .accept(MediaType.APPLICATION_JSON))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.totalRecords", is(expected)));
  }

  private static void assertBadRequest(ResultActions result, String field, String message) throws Exception {
    result.andExpect(status().isBadRequest())
      .andExpect(jsonPath("$.errors[0].code", is("VALIDATION_ERROR")))
      .andExpect(jsonPath("$.errors[0].message", is(message)))
      .andExpect(jsonPath("$.errors[0].parameters", hasSize(1)))
      .andExpect(jsonPath("$.errors[0].parameters[0].key", is(field)))
      .andExpect(jsonPath("$.errors[0].parameters[0].value").doesNotExist());
  }

  private static String okapiUserId() {
    return defaultHeaders().getFirst(XOkapiHeaders.USER_ID);
  }

  private void insertLegacyAccessLog(UUID id) {
    var schema = folioModuleMetadata.getDBSchemaName(TENANT);
    new JdbcTemplate(dataSource).update("INSERT INTO " + schema + ".access_log "
        + "(id, user_id, patron_id, reading_room_id, action, created_date) "
        + "VALUES (?, ?, ?, ?, 'ALLOWED', TIMESTAMP '2025-01-15 10:20:30.123456')",
      id, UUID.randomUUID(), UUID.randomUUID(), READING_ROOM_ID);
  }

  private String insertAccessLog(String createdDate) {
    return insertAccessLog(createdDate, createAccessLog(UUID.randomUUID(), ALLOWED));
  }

  /** Stores the entry with SQL, because auditing always sets the created date to the current time. */
  private String insertAccessLog(String createdDate, AccessLog accessLog) {
    var schema = folioModuleMetadata.getDBSchemaName(TENANT);
    new JdbcTemplate(dataSource).update("INSERT INTO " + schema + ".access_log "
        + "(id, user_id, patron_id, reading_room_id, reading_room_name, service_point_id, action, created_date) "
        + "VALUES (?, ?, ?, ?, ?, ?, ?, CAST(? AS timestamp))",
      accessLog.getId(), accessLog.getUserId(), accessLog.getPatronId(), accessLog.getReadingRoomId(),
      accessLog.getReadingRoomName(), accessLog.getServicePointId(), accessLog.getAction().getValue(), createdDate);
    return accessLog.getId().toString();
  }

  private void removeReadingRoomIfExists() {
    runInTenantContext(() -> {
      patronPermissionRepository.deleteAll();
      accessLogRepository.deleteAll();
      readingRoomRepository.deleteAll();
    });
  }

}
