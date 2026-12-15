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

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import jakarta.websocket.ClientEndpointConfig;
import jakarta.websocket.DeploymentException;
import jakarta.websocket.EncodeException;
import jakarta.websocket.Encoder;
import jakarta.websocket.Endpoint;
import jakarta.websocket.EndpointConfig;
import jakarta.websocket.Session;
import jakarta.websocket.server.ServerEndpointConfig;

import org.junit.Assert;
import org.junit.Test;

public class TestWsSession {

    @Test
    public void testAppendCloseReasonWithTruncation01() {
        doTestAppendCloseReasonWithTruncation(100);
    }


    @Test
    public void testAppendCloseReasonWithTruncation02() {
        doTestAppendCloseReasonWithTruncation(119);
    }


    @Test
    public void testAppendCloseReasonWithTruncation03() {
        doTestAppendCloseReasonWithTruncation(120);
    }


    @Test
    public void testAppendCloseReasonWithTruncation04() {
        doTestAppendCloseReasonWithTruncation(121);
    }


    @Test
    public void testAppendCloseReasonWithTruncation05() {
        doTestAppendCloseReasonWithTruncation(122);
    }


    @Test
    public void testAppendCloseReasonWithTruncation06() {
        doTestAppendCloseReasonWithTruncation(123);
    }


    @Test
    public void testAppendCloseReasonWithTruncation07() {
        doTestAppendCloseReasonWithTruncation(124);
    }


    @Test
    public void testAppendCloseReasonWithTruncation08() {
        doTestAppendCloseReasonWithTruncation(125);
    }


    @Test
    public void testAppendCloseReasonWithTruncation09() {
        doTestAppendCloseReasonWithTruncation(150);
    }


    private void doTestAppendCloseReasonWithTruncation(int reasonLength) {
        StringBuilder reason = new StringBuilder(reasonLength);
        for (int i = 0; i < reasonLength; i++) {
            reason.append('a');
        }

        ByteBuffer buf = ByteBuffer.allocate(256);

        WsSession.appendCloseReasonWithTruncation(buf, reason.toString());

        // Check the position and contents
        if (reasonLength <= 123) {
            Assert.assertEquals(reasonLength, buf.position());
            for (int i = 0; i < reasonLength; i++) {
                Assert.assertEquals('a', buf.get(i));
            }
        } else {
            // Must have been truncated
            Assert.assertEquals(123, buf.position());
            for (int i = 0; i < 120; i++) {
                Assert.assertEquals('a', buf.get(i));
            }
            Assert.assertEquals(0xE2, buf.get(120) & 0xFF);
            Assert.assertEquals(0x80, buf.get(121) & 0xFF);
            Assert.assertEquals(0xA6, buf.get(122) & 0xFF);
        }
    }


    /*
     * The tests below check that the encoders (and the end point instance) that the WebSocket implementation obtains
     * from the instance manager are released when the session can not be created. Instance managers that integrate with
     * dependency injection frameworks (e.g. OpenWebBeans) keep a reference to every instance they create until it is
     * destroyed so any instance that is not destroyed is leaked.
     */
    @Test
    public void testClientSessionEncoderInitFailureReleasesEncoders() throws Exception {
        TesterInstanceManager instanceManager = new TesterInstanceManager();
        ClientEndpointConfig config = ClientEndpointConfig.Builder.create()
                .encoders(encoders(TesterEncoder.class, TesterEncoderInitFails.class)).build();
        try {
            createClientSession(instanceManager, new EndpointHolder(new TesterEndpoint()), config);
            Assert.fail("Session creation should have failed");
        } catch (IllegalStateException expected) {
            // Expected
        }
        instanceManager.assertReleased(0, TesterEncoder.class, TesterEncoderInitFails.class);
    }


    @Test
    public void testClientSessionEncoderCreateFailureReleasesEncoders() throws Exception {
        TesterInstanceManager instanceManager = new TesterInstanceManager();
        ClientEndpointConfig config = ClientEndpointConfig.Builder.create()
                .encoders(encoders(TesterEncoder.class, TesterEncoderCreateFails.class)).build();
        try {
            createClientSession(instanceManager, new EndpointHolder(new TesterEndpoint()), config);
            Assert.fail("Session creation should have failed");
        } catch (DeploymentException expected) {
            // Expected
        }
        instanceManager.assertReleased(0, TesterEncoder.class);
    }


    @Test
    public void testClientSessionEndpointCreateFailureReleasesEncoders() throws Exception {
        TesterInstanceManager instanceManager = new TesterInstanceManager();
        instanceManager.failNewInstance(TesterEndpoint.class);
        ClientEndpointConfig config =
                ClientEndpointConfig.Builder.create().encoders(encoders(TesterEncoder.class)).build();
        try {
            createClientSession(instanceManager, new EndpointClassHolder(TesterEndpoint.class), config);
            Assert.fail("Session creation should have failed");
        } catch (IllegalStateException expected) {
            // Expected
        }
        instanceManager.assertReleased(0, TesterEncoder.class);
    }


    @Test
    public void testClientSessionEndpointRegisterFailureReleasesEncoders() throws Exception {
        TesterInstanceManager instanceManager = new TesterInstanceManager();
        instanceManager.failNewInstance(TesterEndpoint.class);
        ClientEndpointConfig config =
                ClientEndpointConfig.Builder.create().encoders(encoders(TesterEncoder.class)).build();
        try {
            createClientSession(instanceManager, new EndpointHolder(new TesterEndpoint()), config);
            Assert.fail("Session creation should have failed");
        } catch (DeploymentException expected) {
            // Expected
        }
        instanceManager.assertReleased(0, TesterEncoder.class);
    }


    @Test
    public void testServerSessionEncoderInitFailureReleasesEncoders() throws Exception {
        TesterInstanceManager instanceManager = new TesterInstanceManager();
        ServerEndpointConfig config = ServerEndpointConfig.Builder.create(TesterEndpoint.class, "/")
                .encoders(encoders(TesterEncoder.class, TesterEncoderInitFails.class)).build();
        try {
            createServerSession(instanceManager, config);
            Assert.fail("Session creation should have failed");
        } catch (IllegalStateException expected) {
            // Expected
        }
        instanceManager.assertReleased(0, TesterEncoder.class, TesterEncoderInitFails.class);
        Assert.assertFalse(instanceManager.hasRegistered(TesterEndpoint.class));
    }


    @Test
    public void testServerSessionEndpointCreateFailureReleasesEncoders() throws Exception {
        TesterInstanceManager instanceManager = new TesterInstanceManager();
        ServerEndpointConfig config = ServerEndpointConfig.Builder.create(TesterEndpointCreateFails.class, "/")
                .encoders(encoders(TesterEncoder.class)).build();
        try {
            createServerSession(instanceManager, config);
            Assert.fail("Session creation should have failed");
        } catch (DeploymentException expected) {
            // Expected
        }
        instanceManager.assertReleased(0, TesterEncoder.class);
    }


    @Test
    public void testServerSessionEndpointCreateRuntimeFailureReleasesEncoders() throws Exception {
        TesterInstanceManager instanceManager = new TesterInstanceManager();
        instanceManager.failNewInstance(TesterEndpoint.class);
        ServerEndpointConfig config = ServerEndpointConfig.Builder.create(TesterEndpoint.class, "/")
                .encoders(encoders(TesterEncoder.class)).build();
        try {
            createServerSession(instanceManager, config);
            Assert.fail("Session creation should have failed");
        } catch (IllegalStateException expected) {
            // Expected
        }
        instanceManager.assertReleased(0, TesterEncoder.class);
    }


    @Test
    public void testServerSessionEndpointRegisterFailureReleasesEncoders() throws Exception {
        TesterInstanceManager instanceManager = new TesterInstanceManager();
        instanceManager.failNewInstance(TesterEndpoint.class);
        ServerEndpointConfig config = ServerEndpointConfig.Builder.create(TesterEndpoint.class, "/")
                .configurator(new TesterConfigurator()).encoders(encoders(TesterEncoder.class)).build();
        try {
            createServerSession(instanceManager, config);
            Assert.fail("Session creation should have failed");
        } catch (DeploymentException expected) {
            // Expected
        }
        instanceManager.assertReleased(0, TesterEncoder.class);
    }


    @SafeVarargs
    private static List<Class<? extends Encoder>> encoders(Class<? extends Encoder>... encoders) {
        return Arrays.asList(encoders);
    }


    private static WsWebSocketContainer createContainer(TesterInstanceManager instanceManager) {
        WsWebSocketContainer container = new WsWebSocketContainer();
        container.setInstanceManager(instanceManager);
        return container;
    }


    private static WsSession createClientSession(TesterInstanceManager instanceManager,
            ClientEndpointHolder clientEndpointHolder, ClientEndpointConfig config) throws DeploymentException {
        return new WsSession(clientEndpointHolder, new WsRemoteEndpointImplClient(null),
                createContainer(instanceManager), Collections.emptyList(), null, Collections.emptyMap(), false, config);
    }


    private static WsSession createServerSession(TesterInstanceManager instanceManager, ServerEndpointConfig config)
            throws DeploymentException {
        return new WsSession(new WsRemoteEndpointImplClient(null), createContainer(instanceManager), null, null, null,
                null, null, Collections.emptyList(), null, Collections.emptyMap(), false, config);
    }


    public static class TesterEndpoint extends Endpoint {

        @Override
        public void onOpen(Session session, EndpointConfig config) {
            // NO-OP
        }
    }


    public static class TesterEndpointCreateFails extends TesterEndpoint {

        public TesterEndpointCreateFails() {
            throw new IllegalStateException("Endpoint creation failed");
        }
    }


    public static class TesterConfigurator extends ServerEndpointConfig.Configurator {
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


    public static class TesterEncoderInitFails extends TesterEncoder {

        @Override
        public void init(EndpointConfig endpointConfig) {
            throw new IllegalStateException("Encoder initialisation failed");
        }
    }


    public static class TesterEncoderCreateFails extends TesterEncoder {

        public TesterEncoderCreateFails() {
            throw new IllegalStateException("Encoder creation failed");
        }
    }
}
