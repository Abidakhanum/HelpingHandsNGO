package com.helpinghands.ngo;

import java.sql.Connection;

public class Main {
    public static void main(String[] args) {

        Connection con = DBConnection.getConnection();

        if (con != null) {
            System.out.println("Helping Hands NGO database is ready!");

            try {
                con.close();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }
}