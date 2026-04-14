package com.liferay.sample.fbo.portal.cluster.jmx;

import com.liferay.portal.kernel.cluster.ClusterLink;
import com.liferay.portal.kernel.log.Log;
import com.liferay.portal.kernel.log.LogFactoryUtil;

import java.lang.management.ManagementFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import java.util.ArrayList;
import java.util.List;

import javax.management.MBeanServer;

import org.jgroups.JChannel;
import org.jgroups.jmx.JmxConfigurator;

import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Deactivate;
import org.osgi.service.component.annotations.Reference;

@Component(
	immediate = true,
	service = JgroupsJMXBeansManager.class
)
public class JgroupsJMXBeansManager {

	@Activate
	public void activate() {
		try {
			_registerAllChannels();
		}
		catch (Exception exception) {
			_log.error("Unable to register JGroups JMX beans", exception);
		}
	}

	@Deactivate
	public void deactivate() {
		for (JChannel jChannel : _registeredChannels) {
			try {
				JmxConfigurator.unregisterChannel(
					jChannel, _mBeanServer, _domain, jChannel.getClusterName());
			}
			catch (Exception exception) {
				_log.warn(
					"Unable to unregister JGroups JMX beans for cluster " +
						_safeClusterName(jChannel),
					exception);
			}
		}

		_registeredChannels.clear();
	}

	private void _registerAllChannels() throws Exception {
		if (_clusterLink == null) {
			_log.warn("ClusterLink is null");
			return;
		}

		Class<?> clusterLinkImplClass = _clusterLink.getClass();

		Field clusterChannelsField = clusterLinkImplClass.getDeclaredField(
			"_clusterChannels");
		clusterChannelsField.setAccessible(true);

		Object value = clusterChannelsField.get(_clusterLink);

		if (!(value instanceof List<?>)) {
			_log.warn("_clusterChannels is not a List");
			return;
		}

		List<?> clusterChannels = (List<?>)value;

		if (clusterChannels.isEmpty()) {
			_log.warn("No cluster channels found");
			return;
		}

		for (Object clusterChannel : clusterChannels) {
			if (clusterChannel == null) {
				continue;
			}

			JChannel jChannel = _extractJChannel(clusterChannel);

			if (jChannel == null) {
				_log.warn(
					"Unable to extract JChannel from " +
						clusterChannel.getClass().getName());
				continue;
			}

			_registerChannel(jChannel);
		}
	}

	private JChannel _extractJChannel(Object clusterChannel) {
		try {
			Field jChannelField = clusterChannel.getClass().getDeclaredField(
				"_jChannel");
			jChannelField.setAccessible(true);

			Object value = jChannelField.get(clusterChannel);

			if (value instanceof JChannel) {
				return (JChannel)value;
			}

			return null;
		}
		catch (NoSuchFieldException noSuchFieldException) {
			_log.debug(
				"No _jChannel field on " + clusterChannel.getClass().getName(),
				noSuchFieldException);

			return null;
		}
		catch (Exception exception) {
			_log.warn(
				"Unable to read _jChannel on " +
					clusterChannel.getClass().getName(),
				exception);

			return null;
		}
	}

	private void _registerChannel(JChannel jChannel) throws Exception {
		String clusterName = jChannel.getClusterName();
		String logicalName = _getLogicalName(jChannel);

		if (_log.isInfoEnabled()) {
			_log.info(
				"Registering JGroups JMX beans for cluster=" + clusterName +
					", logicalName=" + logicalName);
		}

		try {
			JmxConfigurator.registerChannel(
				jChannel, _mBeanServer, _domain, clusterName, true);

			_registeredChannels.add(jChannel);

			if (_log.isInfoEnabled()) {
				_log.info(
					"Registered JGroups JMX beans for cluster=" + clusterName);
			}
		}
		catch (javax.management.InstanceAlreadyExistsException
					instanceAlreadyExistsException) {

			_log.info(
				"JGroups JMX beans already registered for cluster=" +
					clusterName);
		}
	}

	private String _getLogicalName(JChannel jChannel) {
		try {
			Method method = JChannel.class.getMethod("getName");
			Object value = method.invoke(jChannel);

			return String.valueOf(value);
		}
		catch (Exception exception) {
			return "<unknown>";
		}
	}

	private String _safeClusterName(JChannel jChannel) {
		try {
			return jChannel.getClusterName();
		}
		catch (Exception exception) {
			return "<unknown>";
		}
	}

	private static final Log _log = LogFactoryUtil.getLog(
		JgroupsJMXBeansManager.class);

	private final String _domain = "jgroups";
	private final MBeanServer _mBeanServer =
		ManagementFactory.getPlatformMBeanServer();
	private final List<JChannel> _registeredChannels = new ArrayList<>();

	@Reference
	private ClusterLink _clusterLink;

}