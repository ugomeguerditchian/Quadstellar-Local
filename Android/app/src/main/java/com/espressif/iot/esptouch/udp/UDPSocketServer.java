package com.espressif.iot.esptouch.udp;

import android.content.Context;
import android.net.wifi.WifiManager;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.util.Arrays;

public class UDPSocketServer {
    private DatagramSocket mServerSocket;
    private Context mContext;
    private WifiManager.MulticastLock mLock;
    private volatile boolean mIsClosed;

    /**
     * Constructor of UDP Socket Server
     *
     * @param port          the Socket Server port
     * @param socketTimeout the socket read timeout
     * @param context       the context of the Application
     */
    public UDPSocketServer(int port, int socketTimeout, Context context) {
        this.mContext = context;
        try {
            this.mServerSocket = new DatagramSocket(null);
            this.mServerSocket.setReuseAddress(true);
            this.mServerSocket.bind(new InetSocketAddress(port));
            this.mServerSocket.setSoTimeout(socketTimeout);
        } catch (IOException e) {
            if (mServerSocket != null) mServerSocket.close();
        }
        this.mIsClosed = false;
        WifiManager manager = (WifiManager) mContext.getApplicationContext()
                .getSystemService(Context.WIFI_SERVICE);
        mLock = manager.createMulticastLock("test wifi");
    }

    private synchronized void acquireLock() {
        if (!mIsClosed && mLock != null && !mLock.isHeld()) {
            mLock.acquire();
        }
    }

    private synchronized void releaseLock() {
        if (mLock != null && mLock.isHeld()) {
            try {
                mLock.release();
            } catch (Throwable th) {
                // ignoring this exception, probably wakeLock was already released
            }
        }
    }

    /**
     * Set the socket timeout in milliseconds
     *
     * @param timeout the timeout in milliseconds or 0 for no timeout.
     * @return true whether the timeout is set suc
     */
    public boolean setSoTimeout(int timeout) {
        try {
            this.mServerSocket.setSoTimeout(timeout);
            return true;
        } catch (SocketException e) {
        }
        return false;
    }

    /**
     * Receive one byte from the port and convert it into String
     *
     * @return
     */
    public byte receiveOneByte() {
        try {
            acquireLock();
            DatagramPacket packet = new DatagramPacket(new byte[1], 1);
            mServerSocket.receive(packet);
            return packet.getData()[0];
        } catch (Exception e) {
        }
        return -1;
    }

    /**
     * Receive specific length bytes from the port and convert it into String
     * 21,24,-2,52,-102,-93,-60
     * 15,18,fe,34,9a,a3,c4
     *
     * @return
     */
    public byte[] receiveSpecLenBytes(int len) {
        try {
            acquireLock();
            DatagramPacket packet = new DatagramPacket(new byte[64], 64);
            mServerSocket.receive(packet);
            byte[] recDatas = Arrays.copyOf(packet.getData(), packet.getLength());
            if (recDatas.length != len) {
                return null;
            }
            return recDatas;
        } catch (Exception e) {
        }
        return null;
    }

    public void interrupt() {
        close();
    }

    public synchronized void close() {
        if (!this.mIsClosed) {
            if (mServerSocket != null) mServerSocket.close();
            releaseLock();
            this.mIsClosed = true;
        }
    }

    /** Local change: restrict ESPTouch to the selected Wi-Fi network. */
    public void bindNetwork(android.net.Network network) throws java.io.IOException {
        if (mServerSocket == null || mServerSocket.isClosed()) throw new java.io.IOException();
        network.bindSocket(mServerSocket);
    }

}
