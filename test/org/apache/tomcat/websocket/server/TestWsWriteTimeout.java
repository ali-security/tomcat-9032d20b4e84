/*
 *  Licensed to the Apache Software Foundation (ASF) under one or more
 *  contributor license agreements.  See the NOTICE file distributed with
 *  this work for additional information regarding copyright ownership.
 *  The ASF licenses this file to You under the Apache License, Version 2.0
 *  (the "License"); you may not use this file except in compliance with
 *  the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
package org.apache.tomcat.websocket.server;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Assert;
import org.junit.Test;

import org.apache.tomcat.unittest.TesterServletContext;

public class TestWsWriteTimeout {

    /*
     * Two non-blocking writes with exactly the same timeout expiry must both be tracked and both must time out.
     * Previously, endpoints were held in a set ordered (and de-duplicated) by timeout expiry so the second endpoint was
     * silently dropped and its write never timed out.
     */
    @Test
    public void testSameTimeoutExpiry() {
        WsServerContainer sc = new WsServerContainer(new TesterServletContext());
        WsWriteTimeout wsWriteTimeout = sc.getTimeout();

        long expiry = System.currentTimeMillis() - 1000;
        TesterEndpoint ep1 = new TesterEndpoint(sc, wsWriteTimeout, expiry);
        TesterEndpoint ep2 = new TesterEndpoint(sc, wsWriteTimeout, expiry);

        try {
            wsWriteTimeout.register(ep1);
            wsWriteTimeout.register(ep2);

            wsWriteTimeout.backgroundProcess();

            Assert.assertTrue("Write timeout lost for first endpoint", ep1.getTimeoutCount() > 0);
            Assert.assertTrue("Write timeout lost for second endpoint", ep2.getTimeoutCount() > 0);
        } finally {
            wsWriteTimeout.unregister(ep1);
            wsWriteTimeout.unregister(ep2);
        }
    }


    /*
     * The timeout expiry of a registered endpoint changes when a new write starts. That must not prevent the endpoint
     * from being unregistered (else it, and its connection, are retained and later timed out incorrectly) nor prevent
     * other endpoints from timing out.
     */
    @Test
    public void testTimeoutExpiryChangesWhileRegistered() {
        WsServerContainer sc = new WsServerContainer(new TesterServletContext());
        WsWriteTimeout wsWriteTimeout = sc.getTimeout();

        long now = System.currentTimeMillis();
        TesterEndpoint ep1 = new TesterEndpoint(sc, wsWriteTimeout, now + 60000);
        TesterEndpoint ep2 = new TesterEndpoint(sc, wsWriteTimeout, now + 120000);

        try {
            wsWriteTimeout.register(ep1);
            wsWriteTimeout.register(ep2);

            // New write on ep2 with an earlier expiry than ep1
            ep2.setTimeoutExpiry(now + 30000);
            wsWriteTimeout.register(ep2);

            // Write on ep2 completes
            wsWriteTimeout.unregister(ep2);

            // Both endpoints now (notionally) past expiry
            ep1.setTimeoutExpiry(now - 2000);
            ep2.setTimeoutExpiry(now - 1000);

            wsWriteTimeout.backgroundProcess();

            Assert.assertTrue("Write timeout lost for still registered endpoint", ep1.getTimeoutCount() > 0);
            Assert.assertEquals("Unregistered endpoint timed out", 0, ep2.getTimeoutCount());
        } finally {
            wsWriteTimeout.unregister(ep1);
            wsWriteTimeout.unregister(ep2);
        }
    }


    private static class TesterEndpoint extends WsRemoteEndpointImplServer {

        private final WsWriteTimeout wsWriteTimeout;
        private final AtomicInteger timeoutCount = new AtomicInteger();
        private volatile long timeoutExpiry;

        TesterEndpoint(WsServerContainer serverContainer, WsWriteTimeout wsWriteTimeout, long timeoutExpiry) {
            super(null, null, serverContainer, null);
            this.wsWriteTimeout = wsWriteTimeout;
            this.timeoutExpiry = timeoutExpiry;
        }

        void setTimeoutExpiry(long timeoutExpiry) {
            this.timeoutExpiry = timeoutExpiry;
        }

        int getTimeoutCount() {
            return timeoutCount.get();
        }

        @Override
        protected long getTimeoutExpiry() {
            return timeoutExpiry;
        }

        @Override
        protected void onTimeout(boolean useDispatch, long now) {
            if (getTimeoutExpiry() < now) {
                wsWriteTimeout.unregister(this);
                timeoutCount.incrementAndGet();
            }
        }
    }
}
