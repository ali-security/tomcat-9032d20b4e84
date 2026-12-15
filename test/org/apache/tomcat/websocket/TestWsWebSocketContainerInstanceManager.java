/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.tomcat.websocket;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import jakarta.websocket.ClientEndpoint;
import jakarta.websocket.ClientEndpointConfig;
import jakarta.websocket.EncodeException;
import jakarta.websocket.Encoder;
import jakarta.websocket.Endpoint;
import jakarta.websocket.EndpointConfig;
import jakarta.websocket.OnMessage;
import jakarta.websocket.Session;

import org.junit.Assert;
import org.junit.Test;

/*
 * Checks that the end point instance and the encoders that the client obtains from the instance manager for a
 * WebSocket connection are released (destroyed) once the connection ends, including when the connection could not be
 * fully established. Instance managers that integrate with dependency injection frameworks (e.g. OpenWebBeans) keep a
 * reference to every instance they create until it is destroyed so any instance that is not destroyed is leaked.
 */
public class TestWsWebSocketContainerInstanceManager extends WebSocketBaseTest {

    // 10s should be plenty but some CI systems can be a lot slower
    private static final long RELEASE_TIMEOUT = 30 * 1000;


    @Test
    public void testPojoClientReleasedOnClose() throws Exception {
        startServer(TesterEchoServer.Config.class);

        TesterInstanceManager instanceManager = new TesterInstanceManager();
        WsWebSocketContainer wsContainer = new WsWebSocketContainer();
        wsContainer.setInstanceManager(instanceManager);

        Session wsSession = wsContainer.connectToServer(PojoClient.class,
                new URI("ws://localhost:" + getPort() + TesterEchoServer.Config.PATH_BASIC));
        wsSession.close();

        // The POJO is the instance the instance manager created so it is the POJO that must be destroyed
        instanceManager.assertReleased(RELEASE_TIMEOUT, PojoClient.class, TesterEncoder.class);
    }


    @Test
    public void testFrameCreationFailureReleasesResources() throws Exception {
        startServer(TesterEchoServer.Config.class);

        TesterInstanceManager instanceManager = new TesterInstanceManager();
        WsWebSocketContainer wsContainer = new WsWebSocketContainer();
        wsContainer.setInstanceManager(instanceManager);
        // An invalid buffer size triggers a failure when the WsFrame is created, after the session was created
        wsContainer.setDefaultMaxTextMessageBufferSize(-1);

        List<Class<? extends Encoder>> encoders = new ArrayList<>();
        encoders.add(TesterEncoder.class);
        ClientEndpointConfig clientEndpointConfig = ClientEndpointConfig.Builder.create().encoders(encoders).build();

        try {
            wsContainer.connectToServer(new TesterEndpoint(), clientEndpointConfig,
                    new URI("ws://localhost:" + getPort() + TesterEchoServer.Config.PATH_BASIC));
            Assert.fail("The connection should have failed");
        } catch (IllegalArgumentException expected) {
            // Expected
        }

        instanceManager.assertReleased(RELEASE_TIMEOUT, TesterEndpoint.class, TesterEncoder.class);
    }


    @ClientEndpoint(encoders = TesterEncoder.class)
    public static class PojoClient {

        @OnMessage
        public void onMessage(@SuppressWarnings("unused") String message) {
            // NO-OP
        }
    }


    public static class TesterEndpoint extends Endpoint {

        @Override
        public void onOpen(Session session, EndpointConfig config) {
            // NO-OP
        }
    }


    public static class TesterEncoder implements Encoder.Text<String> {

        @Override
        public String encode(String object) throws EncodeException {
            return object;
        }

        @Override
        public void init(EndpointConfig endpointConfig) {
            // NO-OP
        }

        @Override
        public void destroy() {
            // NO-OP
        }
    }
}
