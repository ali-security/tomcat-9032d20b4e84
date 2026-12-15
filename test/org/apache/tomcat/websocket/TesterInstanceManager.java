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

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

import javax.naming.NamingException;

import org.junit.Assert;

import org.apache.tomcat.InstanceManager;

/**
 * An {@link InstanceManager} that, like the instance managers that integrate with dependency injection frameworks
 * (e.g. OpenWebBeans), keeps a reference to every instance it creates or registers until that instance is passed to
 * {@link #destroyInstance(Object)}. An instance that is never destroyed is never released, i.e. it is leaked. This
 * allows tests to check that the WebSocket implementation releases every instance it obtains from the instance
 * manager.
 */
public class TesterInstanceManager implements InstanceManager {

    private final Set<Object> liveInstances = Collections.synchronizedSet(
            Collections.newSetFromMap(new IdentityHashMap<>()));
    private final Set<Class<?>> registeredTypes = new CopyOnWriteArraySet<>();
    private final Set<Class<?>> failingTypes = new CopyOnWriteArraySet<>();


    /**
     * Configures this instance manager to fail when asked to create or register an instance of the given type.
     * {@link #newInstance(Class)} throws an {@link IllegalStateException} and {@link #newInstance(Object)} throws a
     * {@link NamingException}.
     *
     * @param type The type for which instance creation and registration should fail
     */
    public void failNewInstance(Class<?> type) {
        failingTypes.add(type);
    }


    @Override
    public Object newInstance(Class<?> clazz) throws IllegalAccessException, InvocationTargetException,
            NamingException, InstantiationException, IllegalArgumentException, NoSuchMethodException,
            SecurityException {
        if (failingTypes.contains(clazz)) {
            throw new IllegalStateException("Configured to fail for [" + clazz.getName() + "]");
        }
        Object instance = clazz.getConstructor().newInstance();
        register(instance);
        return instance;
    }


    @Override
    public Object newInstance(String className) throws IllegalAccessException, InvocationTargetException,
            NamingException, InstantiationException, ClassNotFoundException, IllegalArgumentException,
            NoSuchMethodException, SecurityException {
        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        if (cl == null) {
            cl = TesterInstanceManager.class.getClassLoader();
        }
        return newInstance(className, cl);
    }


    @Override
    public Object newInstance(String fqcn, ClassLoader classLoader) throws IllegalAccessException,
            InvocationTargetException, NamingException, InstantiationException, ClassNotFoundException,
            IllegalArgumentException, NoSuchMethodException, SecurityException {
        return newInstance(classLoader.loadClass(fqcn));
    }


    @Override
    public void newInstance(Object o) throws IllegalAccessException, InvocationTargetException, NamingException {
        if (failingTypes.contains(o.getClass())) {
            throw new NamingException("Configured to fail for [" + o.getClass().getName() + "]");
        }
        register(o);
    }


    @Override
    public void destroyInstance(Object o) throws IllegalAccessException, InvocationTargetException {
        liveInstances.remove(o);
    }


    private void register(Object instance) {
        registeredTypes.add(instance.getClass());
        liveInstances.add(instance);
    }


    /**
     * Has this instance manager created or registered at least one instance of the given type?
     *
     * @param type The type to check
     *
     * @return {@code true} if at least one instance of the given type has been created or registered
     */
    public boolean hasRegistered(Class<?> type) {
        for (Class<?> registeredType : registeredTypes) {
            if (type.isAssignableFrom(registeredType)) {
                return true;
            }
        }
        return false;
    }


    /**
     * Returns the instances of the given type that have been created or registered but not yet destroyed.
     *
     * @param type The type of the instances to return
     *
     * @return The instances of the given type that have not yet been destroyed
     */
    public List<Object> getLiveInstances(Class<?> type) {
        List<Object> result = new ArrayList<>();
        synchronized (liveInstances) {
            for (Object instance : liveInstances) {
                if (type.isInstance(instance)) {
                    result.add(instance);
                }
            }
        }
        return result;
    }


    /**
     * Waits for the given types to be registered with this instance manager and then for every instance of those types
     * to be destroyed. Fails if any instance of those types has not been destroyed after the given time.
     *
     * @param timeoutMillis The maximum time to wait
     * @param types         The types for which all instances should have been destroyed
     *
     * @throws InterruptedException If the thread is interrupted while waiting
     */
    public void assertReleased(long timeoutMillis, Class<?>... types) throws InterruptedException {
        long end = System.nanoTime() + timeoutMillis * 1000000L;
        for (Class<?> type : types) {
            while (!hasRegistered(type) && System.nanoTime() < end) {
                Thread.sleep(50);
            }
            Assert.assertTrue("No instance of [" + type.getName() + "] was ever created", hasRegistered(type));
            while (!getLiveInstances(type).isEmpty() && System.nanoTime() < end) {
                Thread.sleep(50);
            }
            Assert.assertEquals("Instances of [" + type.getName() + "] were not released", Collections.emptyList(),
                    getLiveInstances(type));
        }
    }
}
