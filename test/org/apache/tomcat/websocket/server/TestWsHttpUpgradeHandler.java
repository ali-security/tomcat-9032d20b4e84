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
package org.apache.tomcat.websocket.server;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.ServletContextEvent;
import jakarta.websocket.ClientEndpointConfig;
import jakarta.websocket.ContainerProvider;
import jakarta.websocket.DeploymentException;
import jakarta.websocket.EncodeException;
import jakarta.websocket.Encoder;
import jakarta.websocket.Endpoint;
import jakarta.websocket.EndpointConfig;
import jakarta.websocket.OnMessage;
import jakarta.websocket.Session;
import jakarta.websocket.WebSocketContainer;
import jakarta.websocket.server.ServerContainer;
import jakarta.websocket.server.ServerEndpoint;
import jakarta.websocket.server.ServerEndpointConfig;

import org.junit.Assert;
import org.junit.Test;

import org.apache.catalina.Context;
import org.apache.catalina.servlets.DefaultServlet;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.websocket.TesterInstanceManager;
import org.apache.tomcat.websocket.TesterMessageCountClient.TesterProgrammaticEndpoint;
import org.apache.tomcat.websocket.WebSocketBaseTest;

/*
 * Checks that the end point instance and the encoders that the server obtains from the instance manager for a WebSocket
 * connection are released (destroyed) once the connection ends, including when the connection could not be fully
 * established. Instance managers that integrate with dependency injection frameworks (e.g. OpenWebBeans) keep a
 * reference to every instance they create until it is destroyed so any instance that is not destroyed is leaked.
 */
public class TestWsHttpUpgradeHandler extends WebSocketBaseTest {

    // 10s should be plenty but some CI systems can be a lot slower
    private static final long RELEASE_TIMEOUT = 30 * 1000;


    @Test
    public void testOnOpenFailureReleasesResources() throws Exception {
        TesterInstanceManager instanceManager = startServerWithInstanceManager(OnOpenFailConfig.class);

        // The server closes the connection so there is no need for the client to close it
        connect(OnOpenFailConfig.PATH);

        instanceManager.assertReleased(RELEASE_TIMEOUT, OnOpenFailEndpoint.class, TesterEncoder.class);
    }


    @Test
    public void testFrameCreationFailureReleasesResources() throws Exception {
        TesterInstanceManager instanceManager = startServerWithInstanceManager(FrameCreationFailConfig.class);

        // The server closes the connection so there is no need for the client to close it
        connect(FrameCreationFailConfig.PATH);

        instanceManager.assertReleased(RELEASE_TIMEOUT, TesterEndpoint.class, TesterEncoder.class);
    }


    @Test
    public void testPojoEndpointReleasedOnClose() throws Exception {
        TesterInstanceManager instanceManager = startServerWithInstanceManager(PojoConfig.class);

        Session wsSession = connect(PojoEndpoint.PATH);
        Assert.assertNotNull(wsSession);
        wsSession.close();

        // The POJO is the instance the instance manager created so it is the POJO that must be destroyed
        instanceManager.assertReleased(RELEASE_TIMEOUT, PojoEndpoint.class, TesterEncoder.class);
    }


    private TesterInstanceManager startServerWithInstanceManager(Class<? extends WsContextListener> configClass)
            throws Exception {
        Tomcat tomcat = getTomcatInstance();
        // No file system docBase required
        Context ctx = getProgrammaticRootContext();
        TesterInstanceManager instanceManager = new TesterInstanceManager();
        ctx.setInstanceManager(instanceManager);
        ctx.addApplicationListener(configClass.getName());
        Tomcat.addServlet(ctx, "default", new DefaultServlet());
        ctx.addServletMapping("/", "default");

        tomcat.start();
        return instanceManager;
    }


    private Session connect(String path) throws Exception {
        WebSocketContainer wsContainer = ContainerProvider.getWebSocketContainer();
        try {
            return wsContainer.connectToServer(TesterProgrammaticEndpoint.class,
                    ClientEndpointConfig.Builder.create().build(), new URI("ws://localhost:" + getPort() + path));
        } catch (DeploymentException e) {
            // The server may close the connection before the client completes the connection. That is fine for these
            // tests as they only check the resources used by the server.
            return null;
        }
    }


    private static List<Class<? extends Encoder>> encoders() {
        List<Class<? extends Encoder>> encoders = new ArrayList<>();
        encoders.add(TesterEncoder.class);
        return encoders;
    }


    public static class OnOpenFailConfig extends TesterEndpointConfig {

        public static final String PATH = "/onOpenFail";

        @Override
        protected ServerEndpointConfig getServerEndpointConfig() {
            return ServerEndpointConfig.Builder.create(OnOpenFailEndpoint.class, PATH).encoders(encoders()).build();
        }
    }


    public static class OnOpenFailEndpoint extends Endpoint {

        @Override
        public void onOpen(Session session, EndpointConfig config) {
            throw new IllegalStateException("onOpen failed");
        }
    }


    public static class FrameCreationFailConfig extends TesterEndpointConfig {

        public static final String PATH = "/frameCreationFail";

        @Override
        public void contextInitialized(ServletContextEvent sce) {
            super.contextInitialized(sce);
            ServerContainer sc = (ServerContainer) sce.getServletContext()
                    .getAttribute(Constants.SERVER_CONTAINER_SERVLET_CONTEXT_ATTRIBUTE);
            // An invalid buffer size triggers a failure when the WsFrame is created, after the session was created
            sc.setDefaultMaxTextMessageBufferSize(-1);
        }

        @Override
        protected ServerEndpointConfig getServerEndpointConfig() {
            return ServerEndpointConfig.Builder.create(TesterEndpoint.class, PATH).encoders(encoders()).build();
        }
    }


    public static class TesterEndpoint extends Endpoint {

        @Override
        public void onOpen(Session session, EndpointConfig config) {
            // NO-OP
        }
    }


    public static class PojoConfig extends TesterEndpointConfig {

        @Override
        protected Class<?> getEndpointClass() {
            return PojoEndpoint.class;
        }
    }


    @ServerEndpoint(value = PojoEndpoint.PATH, encoders = TesterEncoder.class)
    public static class PojoEndpoint {

        public static final String PATH = "/pojo";

        @OnMessage
        public String echo(String message) {
            return message;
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
